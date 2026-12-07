import http from "node:http";
import { randomBytes, timingSafeEqual } from "node:crypto";
import { lookup } from "node:dns/promises";
import { isIP } from "node:net";
import { chromium } from "playwright";

const PORT = Number(process.env.PORT || 8080);
const TOKEN = process.env.BROWSER_RUNNER_TOKEN || "";
const requestedMaxSessions = Number(process.env.MAX_SESSIONS || 8);
const MAX_SESSIONS = Number.isSafeInteger(requestedMaxSessions) && requestedMaxSessions > 0
  ? Math.min(requestedMaxSessions, 32)
  : 8;
const EVAL_TIMEOUT_MS = 10_000;
const SESSION_TTL_MS = 30 * 60 * 1000;
const sessions = new Map();
let pendingSessions = 0;

if (TOKEN.length < 32) {
  console.error("BROWSER_RUNNER_TOKEN must be a random secret of at least 32 characters.");
  process.exit(1);
}

function authorized(req) {
  const value = req.headers.authorization || "";
  const candidate = value.startsWith("Bearer ") ? value.slice(7) : "";
  const a = Buffer.from(candidate);
  const b = Buffer.from(TOKEN);
  return a.length === b.length && timingSafeEqual(a, b);
}

function privateIp(ip) {
  if (isIP(ip) === 4) {
    const p = ip.split(".").map(Number);
    return p[0] === 0 || p[0] === 10 || p[0] === 127 ||
      (p[0] === 169 && p[1] === 254) ||
      (p[0] === 172 && p[1] >= 16 && p[1] <= 31) ||
      (p[0] === 192 && p[1] === 168) ||
      (p[0] === 100 && p[1] >= 64 && p[1] <= 127) ||
      p[0] >= 224;
  }
  if (isIP(ip) === 6) {
    const x = ip.toLowerCase();
    // Deny loopback, unspecified, link-local, unique-local, IPv4-mapped and non-global IPv6.
    return x === "::" || x === "::1" || x.startsWith("fe8") || x.startsWith("fe9") ||
      x.startsWith("fea") || x.startsWith("feb") || x.startsWith("fc") ||
      x.startsWith("fd") || x.startsWith("::ffff:") || !/^2[0-9a-f]{3}:/.test(x);
  }
  return true;
}

async function validateUrl(value) {
  let url;
  try { url = new URL(value); } catch { throw new Error("Invalid URL"); }
  if (!["http:", "https:"].includes(url.protocol)) throw new Error("Only HTTP/HTTPS is allowed");
  if (url.username || url.password) throw new Error("Embedded URL credentials are forbidden");
  const host = url.hostname.toLowerCase();
  if (!host || host === "localhost" || host.endsWith(".localhost") ||
      host.endsWith(".local") || host.endsWith(".internal") || host.endsWith(".home.arpa")) {
    throw new Error("Local hostnames are blocked");
  }
  if (isIP(host)) {
    if (privateIp(host)) throw new Error("Private or reserved IP is blocked");
  } else {
    const records = await lookup(host, { all: true, verbatim: true });
    if (!records.length || records.some(r => privateIp(r.address))) {
      throw new Error("Hostname resolves to a private or reserved address");
    }
  }
  return url;
}

async function readJson(req) {
  let body = "";
  for await (const chunk of req) {
    body += chunk;
    if (body.length > 64 * 1024) throw new Error("Request body too large");
  }
  return body ? JSON.parse(body) : {};
}

async function getSession(id, create = false) {
  if (!/^[A-Za-z0-9_-]{8,80}$/.test(id)) throw new Error("Invalid session id");
  let session = sessions.get(id);
  if (session && Date.now() - session.lastUsed > SESSION_TTL_MS) {
    await session.context.close().catch(() => {});
    await session.browser.close().catch(() => {});
    sessions.delete(id);
    session = undefined;
  }
  if (!session && create) {
    if (sessions.size + pendingSessions >= MAX_SESSIONS) throw new Error("Browser session capacity reached");
    pendingSessions++;
    let browser;
    let context;
    try {
      browser = await chromium.launch({ headless: true, args: ["--no-sandbox"] });
      context = await browser.newContext({ acceptDownloads: false, serviceWorkers: "block" });
      const page = await context.newPage();
      await context.route("**/*", async route => {
        try {
          const url = route.request().url();
          if (["about:blank", "data:"].some(prefix => url.startsWith(prefix))) return route.continue();
          await validateUrl(url);
          return route.continue();
        } catch {
          return route.abort("blockedbyclient");
        }
      });
      session = { browser, context, page, lastUsed: Date.now() };
      sessions.set(id, session);
    } catch (error) {
      await context?.close().catch(() => {});
      await browser?.close().catch(() => {});
      throw error;
    } finally {
      pendingSessions--;
    }
  }
  if (!session) throw new Error("Session not found");
  session.lastUsed = Date.now();
  return session;
}

function send(res, status, body) {
  res.writeHead(status, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" });
  res.end(JSON.stringify(body));
}

const server = http.createServer(async (req, res) => {
  if (req.method === "GET" && req.url === "/health") return send(res, 200, { status: "ok" });
  if (!authorized(req)) return send(res, 401, { error: "Unauthorized" });
  try {
    const url = new URL(req.url, "http://runner.local");
    if (req.method === "POST" && url.pathname === "/browser/sessions") {
      if (sessions.size + pendingSessions >= MAX_SESSIONS) return send(res, 429, { error: "Session capacity reached" });
      const id = "br_" + randomBytes(18).toString("hex");
      await getSession(id, true);
      return send(res, 201, { sessionId: id });
    }
    const match = url.pathname.match(/^\/browser\/sessions\/([A-Za-z0-9_-]{8,80})(?:\/(open|eval))?$/);
    if (!match) return send(res, 404, { error: "Not found" });
    const [, id, action] = match;
    if (req.method === "DELETE" && !action) {
      const session = sessions.get(id);
      if (session) {
        sessions.delete(id);
        await session.context.close().catch(() => {});
        await session.browser.close().catch(() => {});
      }
      return send(res, 200, { ok: true });
    }
    if (req.method === "POST" && action === "open") {
      const body = await readJson(req);
      const target = await validateUrl(String(body.url || ""));
      const session = await getSession(id, true);
      await session.page.goto(target.href, { waitUntil: "domcontentloaded", timeout: 25000 });
      return send(res, 200, { ok: true, url: session.page.url() });
    }
    if (req.method === "POST" && action === "eval") {
      const body = await readJson(req);
      const js = String(body.js || "");
      if (!js || js.length > 8000) return send(res, 400, { error: "js is required (max 8000 chars)" });
      const session = await getSession(id);
      let timeoutHandle;
      let timedOut = false;
      const timeout = new Promise((_, reject) => {
        timeoutHandle = setTimeout(() => {
          timedOut = true;
          reject(new Error("Page evaluation timed out; browser session closed"));
        }, EVAL_TIMEOUT_MS);
      });
      try {
        const result = await Promise.race([
          session.page.evaluate(source => {
            // Executes only in the isolated page context, never in the Node.js process.
            return (0, eval)(source);
          }, js),
          timeout
        ]);
        const text = typeof result === 'string' ? result : JSON.stringify(result);
        return send(res, 200, { result: text == null ? null : String(text).slice(0, 32000) });
      } catch (error) {
        if (timedOut) {
          sessions.delete(id);
          await session.context.close().catch(() => {});
          await session.browser.close().catch(() => {});
        }
        throw error;
      } finally {
        clearTimeout(timeoutHandle);
      }
    }
    return send(res, 405, { error: "Method not allowed" });
  } catch (error) {
    const message = String(error?.message || "Request failed").slice(0, 240);
    return send(res, 400, { error: message });
  }
});

const sweeper = setInterval(async () => {
  for (const [id, session] of sessions) {
    if (Date.now() - session.lastUsed > SESSION_TTL_MS) {
      sessions.delete(id);
      await session.context.close().catch(() => {});
      await session.browser.close().catch(() => {});
    }
  }
}, 60_000);
sweeper.unref();

server.listen(PORT, "0.0.0.0", () => console.log("Browser runner listening on port " + PORT));
