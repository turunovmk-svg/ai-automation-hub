export interface Env {
  DB: D1Database;
  AUTH_SECRET: string;
  TIKTOK_CLIENT_KEY?: string;
  TIKTOK_CLIENT_SECRET?: string;
  TIKTOK_REDIRECT_URI?: string;
}

type UserRow = {
  id: string;
  username: string;
  password_salt: string;
  password_hash: string;
};

type Claims = { sub: string; exp: number; iat?: number; nbf?: number };

const encoder = new TextEncoder();
const MAX_BODY_BYTES = 1_000_000;
const MAX_SCRIPTS = 500;
const MAX_SCRIPT_BYTES = 200_000;
const TOKEN_TTL_SECONDS = 30 * 24 * 60 * 60;

/** Fail closed when JWT signing is misconfigured; never issue predictable tokens. */
export function authConfigurationIsValid(env: Env): boolean {
  if (typeof env.AUTH_SECRET !== "string") return false;
  const secret = env.AUTH_SECRET;
  if (encoder.encode(secret).byteLength < 32 || secret !== secret.trim()) return false;
  // Length alone accepts obvious low-entropy placeholders such as 32 repeated
  // characters. This is a sanity check, not a substitute for generating a random secret.
  if (new Set(Array.from(secret)).size < 8) return false;
  if (/^(?:change.?me|replace.?me|your.?secret|example|password|secret)[s_-]*$/i.test(secret)) return false;
  return true;
}

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
    },
  });
}

function base64url(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function decodeBase64url(value: string): Uint8Array {
  const base64 = value.replace(/-/g, "+").replace(/_/g, "/");
  const padded = base64 + "=".repeat((4 - (base64.length % 4)) % 4);
  const binary = atob(padded);
  return Uint8Array.from(binary, (char) => char.charCodeAt(0));
}

function constantTimeEqual(a: Uint8Array, b: Uint8Array): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
  return diff === 0;
}

// Cloudflare Workers Web Crypto rejects PBKDF2 iteration counts above 100,000.
// Keep registration and login compatible with the production runtime limit.
const PBKDF2_ITERATIONS = 100_000;

async function passwordHash(password: string, salt: Uint8Array): Promise<Uint8Array> {
  const material = await crypto.subtle.importKey("raw", encoder.encode(password), "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt, iterations: PBKDF2_ITERATIONS, hash: "SHA-256" },
    material,
    256,
  );
  return new Uint8Array(bits);
}

async function signToken(userId: string, secret: string): Promise<string> {
  const header = base64url(encoder.encode(JSON.stringify({ alg: "HS256", typ: "JWT" })));
  const payload = base64url(encoder.encode(JSON.stringify({
    sub: userId,
    exp: Math.floor(Date.now() / 1000) + TOKEN_TTL_SECONDS,
  } satisfies Claims)));
  const input = `${header}.${payload}`;
  const key = await crypto.subtle.importKey(
    "raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"],
  );
  const signature = new Uint8Array(await crypto.subtle.sign("HMAC", key, encoder.encode(input)));
  return `${input}.${base64url(signature)}`;
}

/** Exported for direct unit coverage of the same verifier used by every protected route. */
export async function verifyToken(token: string, secret: string): Promise<Claims | null> {
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  try {
    // Pin the accepted JWT algorithm before verifying the signature. The verifier
    // must never infer an algorithm from untrusted token metadata.
    const header = JSON.parse(new TextDecoder().decode(decodeBase64url(parts[0]))) as {
      alg?: unknown;
      typ?: unknown;
    };
    if (!header || typeof header !== "object" || Array.isArray(header) || header.alg !== "HS256" ||
        (header.typ !== undefined &&
          (typeof header.typ !== "string" || header.typ.toUpperCase() !== "JWT"))) return null;

    const input = `${parts[0]}.${parts[1]}`;
    const key = await crypto.subtle.importKey(
      "raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["verify"],
    );
    const valid = await crypto.subtle.verify("HMAC", key, decodeBase64url(parts[2]), encoder.encode(input));
    if (!valid) return null;
    const claims = JSON.parse(new TextDecoder().decode(decodeBase64url(parts[1]))) as Claims;
    const now = Date.now() / 1000;
    const clockSkewSeconds = 60;
    if (typeof claims.sub !== "string" || !claims.sub ||
        typeof claims.exp !== "number" || !Number.isFinite(claims.exp) ||
        claims.exp <= now || claims.exp > now + TOKEN_TTL_SECONDS + clockSkewSeconds) return null;
    if (claims.nbf !== undefined &&
        (typeof claims.nbf !== "number" || !Number.isFinite(claims.nbf) ||
         claims.nbf > now + clockSkewSeconds || claims.nbf > claims.exp)) return null;
    if (claims.iat !== undefined &&
        (typeof claims.iat !== "number" || !Number.isFinite(claims.iat) ||
         claims.iat > now + clockSkewSeconds || claims.iat > claims.exp ||
         claims.exp - claims.iat > TOKEN_TTL_SECONDS + clockSkewSeconds)) return null;
    return claims;
  } catch {
    return null;
  }
}

async function readJson(request: Request): Promise<Record<string, unknown> | null> {
  const lengthHeader = request.headers.get("content-length");
  const length = lengthHeader == null ? 0 : Number(lengthHeader);
  if (!Number.isFinite(length) || length < 0 || length > MAX_BODY_BYTES) return null;
  if (!request.body) return null;

  // Stream and enforce the cap before buffering the complete request body.
  const reader = request.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  try {
    while (true) {
      const part = await reader.read();
      if (part.done) break;
      total += part.value.byteLength;
      if (total > MAX_BODY_BYTES) {
        await reader.cancel();
        return null;
      }
      chunks.push(part.value);
    }
  } catch {
    return null;
  } finally {
    try { reader.releaseLock(); } catch { /* already released by runtime */ }
  }

  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  try {
    const value = JSON.parse(new TextDecoder().decode(bytes));
    return value && typeof value === "object" && !Array.isArray(value) ? value : null;
  } catch {
    return null;
  }
}

async function authorizedUser(request: Request, env: Env): Promise<string | null> {
  const header = request.headers.get("authorization") || "";
  const match = /^Bearer\s+(.+)$/i.exec(header);
  if (!match) return null;
  const claims = await verifyToken(match[1], env.AUTH_SECRET);
  if (!claims) return null;
  const user = await env.DB.prepare("SELECT id FROM users WHERE id = ?").bind(claims.sub).first<{ id: string }>();
  return user?.id || null;
}

/** Parse a persisted workflow defensively so one damaged legacy row cannot break account sync. */
function parseStoredWorkflow(raw: string): Record<string, unknown> | null {
  try {
    const value: unknown = JSON.parse(raw);
    if (!value || typeof value !== "object" || Array.isArray(value)) return null;
    return value as Record<string, unknown>;
  } catch {
    return null;
  }
}

/** Stable serialization prevents property-order-only false sync conflicts.
 * Explicit depth/node budgets prevent adversarial nested JSON from exhausting the Worker stack/CPU.
 */
function stableJson(value: unknown, depth = 0, budget: { nodes: number } = { nodes: 0 }): string {
  if (depth > 64 || ++budget.nodes > 50_000) {
    throw new Error("Workflow JSON structure exceeds supported limits");
  }
  if (Array.isArray(value)) {
    return "[" + value.map((item) => stableJson(item, depth + 1, budget)).join(",") + "]";
  }
  if (value !== null && typeof value === "object") {
    const object = value as Record<string, unknown>;
    return "{" + Object.keys(object).sort().map((key) =>
      JSON.stringify(key) + ":" + stableJson(object[key], depth + 1, budget)
    ).join(",") + "}";
  }
  return JSON.stringify(value) ?? "null";
}

const SECRET_VALUE_PLACEHOLDER = /^\{\{secret:[A-Za-z0-9_.-]+}}$/;
const BEARER_SECRET_PLACEHOLDER = /^Bearer\s+\{\{secret:[A-Za-z0-9_.-]+}}$/i;
const SENSITIVE_CREDENTIAL_NAMES = new Set([
  "authorization", "proxy-authorization", "proxy_authorization", "cookie", "set-cookie", "x-api-key", "api-key",
  "api_key", "token", "access_token", "refresh_token", "client_secret", "password", "secret",
  "session", "access-key", "x-access-key", "x-auth-token",
]);

function isSensitiveCredentialName(name: string): boolean {
  const normalized = name.trim().toLowerCase().replace(/[\s-]+/g, "_");
  return SENSITIVE_CREDENTIAL_NAMES.has(normalized) ||
    /(?:^|_)(?:token|secret|password|api_key|access_key|cookie)(?:$|_)/.test(normalized);
}

function isAllowedCredentialPlaceholder(name: string, value: unknown): boolean {
  if (typeof value !== "string") return false;
  const trimmed = value.trim();
  return SECRET_VALUE_PLACEHOLDER.test(trimmed) ||
    ((name.trim().toLowerCase() === "authorization" ||
      name.trim().toLowerCase() === "proxy-authorization") &&
      BEARER_SECRET_PLACEHOLDER.test(trimmed));
}

function hasLiteralSensitiveBodyCredential(body: string): boolean {
  const pattern = /["']?(?:access[_-]?token|refresh[_-]?token|api[_-]?key|client[_-]?secret|password|authorization|cookie|secret|token)["']?\s*[:=]\s*["']?((?:Bearer\s+\{\{secret:[A-Za-z0-9_.-]+}})|\{\{secret:[A-Za-z0-9_.-]+}}|[^"'&\s,}]+)/gi;
  for (const match of body.matchAll(pattern)) {
    const value = (match[1] || "").trim();
    if (value && !SECRET_VALUE_PLACEHOLDER.test(value) && !BEARER_SECRET_PLACEHOLDER.test(value)) return true;
  }
  return false;
}

function hasLiteralSensitiveUrlQuery(rawUrl: string): boolean {
  const query = rawUrl.split("#", 1)[0].split("?", 2)[1];
  if (!query) return false;
  for (const part of query.split("&")) {
    if (!part) continue;
    const [rawName, ...rawValueParts] = part.split("=");
    let name = rawName;
    try { name = decodeURIComponent(rawName.replace(/\+/g, " ")); } catch { /* conservative raw name */ }
    if (!isSensitiveCredentialName(name)) continue;
    const value = rawValueParts.join("=").trim();
    if (value && !SECRET_VALUE_PLACEHOLDER.test(value)) return true;
  }
  return false;
}

function hasLiteralSensitiveUrlPath(rawUrl: string): boolean {
  let pathname = "";
  try { pathname = new URL(rawUrl).pathname; } catch { return false; }
  if (/\/bot[0-9]{6,}:[A-Za-z0-9_-]{20,}/i.test(pathname)) return true;
  const segments = pathname.split("/").filter(Boolean);
  for (let index = 0; index < segments.length - 1; index++) {
    let name = segments[index];
    try { name = decodeURIComponent(name); } catch { /* keep raw segment */ }
    if (!/^(?:access[_-]?token|refresh[_-]?token|api[_-]?key|secret|password)$/i.test(name)) continue;
    const value = segments[index + 1];
    if (value && !SECRET_VALUE_PLACEHOLDER.test(value)) return true;
  }
  return false;
}

/**
 * Reject obvious inline credentials before persisting workflows in D1.
 * Android has matching editor/sync guards, but the API must not trust clients.
 */
export function containsInlineWorkflowCredential(value: unknown, depth = 0): boolean {
  if (depth > 64) return true;
  if (Array.isArray(value)) return value.some((item) => containsInlineWorkflowCredential(item, depth + 1));
  if (!value || typeof value !== "object") return false;
  const record = value as Record<string, unknown>;
  if (record.type === "x-publish-text" && typeof record.text === "string" &&
      /\{\{\s*secret:[A-Za-z0-9_.-]+}}/i.test(record.text)) return true;
  if (record.type === "open-url" && typeof record.url === "string") {
    const rawUrl = record.url;
    const isCleartext = (() => {
      try { return new URL(rawUrl).protocol === "http:"; } catch { return false; }
    })();
    if (isCleartext && (
      hasLiteralSensitiveUrlQuery(rawUrl) ||
      hasLiteralSensitiveUrlPath(rawUrl) ||
      /\{\{\s*secret:[A-Za-z0-9_.-]+}}/i.test(rawUrl)
    )) return true;
  }
  if (record.type === "http-request") {
    const rawUrl = typeof record.url === "string" ? record.url : "";
    const isCleartext = (() => {
      try { return new URL(rawUrl).protocol === "http:"; } catch { return false; }
    })();
    if (isCleartext) {
      const headersForTransport = record.headers && typeof record.headers === "object" && !Array.isArray(record.headers)
        ? Object.entries(record.headers as Record<string, unknown>) : [];
      const queryForTransport = record.query && typeof record.query === "object" && !Array.isArray(record.query)
        ? Object.entries(record.query as Record<string, unknown>) : [];
      const credentialHeader = headersForTransport.some(([name, value]) =>
        isSensitiveCredentialName(name) && typeof value === "string" && value.trim().length > 0
      );
      const credentialQuery = queryForTransport.some(([name, value]) =>
        isSensitiveCredentialName(name) && typeof value === "string" && value.trim().length > 0
      );
      const templates = [
        rawUrl,
        typeof record.body === "string" ? record.body : "",
        ...headersForTransport.map(([, value]) => typeof value === "string" ? value : ""),
        ...queryForTransport.map(([, value]) => typeof value === "string" ? value : ""),
      ];
      const containsSecretReference = templates.some((item) => /\{\{\s*secret:[A-Za-z0-9_.-]+}}/i.test(item));
      if (credentialHeader || credentialQuery || hasLiteralSensitiveUrlQuery(rawUrl) || hasLiteralSensitiveUrlPath(rawUrl) ||
          (typeof record.body === "string" && hasLiteralSensitiveBodyCredential(record.body)) ||
          containsSecretReference) return true;
    }
    const headers = record.headers;
    if (headers && typeof headers === "object" && !Array.isArray(headers)) {
      for (const [name, headerValue] of Object.entries(headers as Record<string, unknown>)) {
        if (isSensitiveCredentialName(name) && !isAllowedCredentialPlaceholder(name, headerValue)) return true;
      }
    }
    const query = record.query;
    if (query && typeof query === "object" && !Array.isArray(query)) {
      for (const [name, queryValue] of Object.entries(query as Record<string, unknown>)) {
        if (isSensitiveCredentialName(name) &&
            (typeof queryValue !== "string" ||
              (queryValue.trim() && !SECRET_VALUE_PLACEHOLDER.test(queryValue.trim())))) return true;
      }
    }
    if (typeof record.url === "string" && hasLiteralSensitiveUrlQuery(record.url)) return true;
    if (typeof record.body === "string" && hasLiteralSensitiveBodyCredential(record.body)) return true;
  }
  return Object.values(record).some((item) => containsInlineWorkflowCredential(item, depth + 1));
}

export function validateScript(value: unknown): { id: string; name: string; version: number; json: string } | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) return null;
  const item = value as Record<string, unknown>;
  if (typeof item.id !== "string" || !/^[A-Za-z0-9._:-]{1,128}$/.test(item.id)) return null;
  if (typeof item.name !== "string" || !item.name.trim() || item.name.length > 200) return null;
  if (!Array.isArray(item.steps) || item.steps.length > 10_000) return null;
  if (containsInlineWorkflowCredential(item.steps)) return null;
  const version = item.version === undefined ? 1 :
    (Number.isSafeInteger(item.version) && Number(item.version) > 0 &&
      Number(item.version) <= 2_147_483_647 ? Number(item.version) : null);
  if (version === null) return null;
  try {
    const serialized = stableJson(item);
    if (encoder.encode(serialized).byteLength > MAX_SCRIPT_BYTES) return null;
    return { id: item.id, name: item.name.trim(), version, json: serialized };
  } catch {
    return null;
  }
}

async function rateLimitExceeded(request: Request, env: Env, action: string): Promise<boolean> {
  // Cloudflare supplies CF-Connecting-IP at the edge. Store only a SHA-256 digest,
  // not the raw IP address. Limits are per action and fixed 15-minute window.
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  const windowBucket = Math.floor(Date.now() / (15 * 60 * 1000));
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(ip)));
  const key = base64url(digest);
  const row = await env.DB.prepare(
    `INSERT INTO auth_rate_limits (action, ip_hash, window_bucket, attempts)
     VALUES (?, ?, ?, 1)
     ON CONFLICT(action, ip_hash, window_bucket) DO UPDATE SET attempts = attempts + 1
     RETURNING attempts`,
  ).bind(action, key, windowBucket).first<{ attempts: number }>();
  // Best-effort cleanup of old buckets; bounded to a small recent window.
  await env.DB.prepare("DELETE FROM auth_rate_limits WHERE window_bucket < ?")
    .bind(windowBucket - 2).run();
  return (row?.attempts ?? 1) > 10;
}

async function register(request: Request, env: Env): Promise<Response> {
  const body = await readJson(request);
  const username = typeof body?.username === "string" ? body.username.trim() : "";
  const password = typeof body?.password === "string" ? body.password : "";
  if (!/^[A-Za-z0-9_.-]{3,64}$/.test(username) || password.length < 12 || password.length > 1024) {
    return json({ success: false, error: "Use a 3–64 character username and a password of at least 12 characters." }, 400);
  }
  const id = crypto.randomUUID();
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const hash = await passwordHash(password, salt);
  try {
    await env.DB.prepare(
      "INSERT INTO users (id, username, password_salt, password_hash, created_at) VALUES (?, ?, ?, ?, ?)",
    ).bind(id, username, base64url(salt), base64url(hash), new Date().toISOString()).run();
  } catch {
    return json({ success: false, error: "Account could not be created; username may already be taken." }, 409);
  }
  return json({ success: true, token: await signToken(id, env.AUTH_SECRET), user: { id, username } }, 201);
}

async function login(request: Request, env: Env): Promise<Response> {
  const body = await readJson(request);
  const username = typeof body?.username === "string" ? body.username.trim() : "";
  const password = typeof body?.password === "string" ? body.password : "";
  if (!username || !password || username.length > 64 || password.length > 1024) {
    return json({ success: false, error: "Invalid username or password." }, 400);
  }
  const user = await env.DB.prepare(
    "SELECT id, username, password_salt, password_hash FROM users WHERE username = ? COLLATE NOCASE",
  ).bind(username).first<UserRow>();
  if (!user) {
    // Keep the missing-user path close to the existing-user path in cost so the
    // login endpoint does not trivially reveal whether a username is registered.
    await passwordHash(password, new Uint8Array(16));
    return json({ success: false, error: "Invalid username or password." }, 401);
  }
  const expected = decodeBase64url(user.password_hash);
  const actual = await passwordHash(password, decodeBase64url(user.password_salt));
  if (!constantTimeEqual(expected, actual)) return json({ success: false, error: "Invalid username or password." }, 401);
  return json({ success: true, token: await signToken(user.id, env.AUTH_SECRET), user: { id: user.id, username: user.username } });
}

/** Equal versions must identify the exact same saved workflow. Otherwise two devices
 * edited the same version independently; reject rather than silently applying last-write-wins.
 */
async function hasDeletionConflict(
  env: Env,
  userId: string,
  script: { id: string; version: number },
): Promise<boolean> {
  const tombstone = await env.DB.prepare(
    "SELECT version FROM deleted_scripts WHERE user_id = ? AND script_id = ?",
  ).bind(userId, script.id).first<{ version: number }>();
  return !!tombstone && script.version <= tombstone.version;
}

export function isStaleWorkflowWrite(incomingVersion: number, storedVersion: number | null): boolean {
  return storedVersion !== null && storedVersion > incomingVersion;
}

async function hasNewerWorkflowVersion(
  env: Env,
  userId: string,
  script: { id: string; version: number },
): Promise<boolean> {
  const existing = await env.DB.prepare(
    "SELECT version FROM scripts WHERE user_id = ? AND script_id = ?",
  ).bind(userId, script.id).first<{ version: number }>();
  return isStaleWorkflowWrite(script.version, existing?.version ?? null);
}

async function hasVersionConflict(
  env: Env,
  userId: string,
  script: { id: string; version: number; json: string },
): Promise<boolean> {
  const existing = await env.DB.prepare(
    "SELECT version, script_json FROM scripts WHERE user_id = ? AND script_id = ?",
  ).bind(userId, script.id).first<{ version: number; script_json: string }>();
  if (!existing || existing.version !== script.version) return false;
  try {
    return stableJson(JSON.parse(existing.script_json)) !== script.json;
  } catch {
    // Corrupt persisted data is a conflict; never overwrite it silently.
    return true;
  }
}

/**
 * A single workflow identity must appear at most once across the complete sync batch.
 * This includes contradictions where an ID is both a live workflow and a tombstone.
 * Reject before DB writes so request order cannot change deletion/restore semantics.
 */
/**
 * A deletion is actionable only if it is not older than either the current live
 * workflow or the server's existing tombstone. Stale delete intent must not create
 * a tombstone alongside a newer live workflow.
 */
export function shouldApplyRemoteDeletion(
  deletionVersion: number,
  existingScriptVersion: number | null,
  existingTombstoneVersion: number | null,
): boolean {
  if (existingScriptVersion !== null && existingScriptVersion > deletionVersion) return false;
  if (existingTombstoneVersion !== null && existingTombstoneVersion > deletionVersion) return false;
  return true;
}

export function hasUniqueSyncIdentities(
  scripts: Array<{ id: string }>,
  deletions: Array<{ id: string }>,
): boolean {
  const ids = [...scripts.map((item) => item.id), ...deletions.map((item) => item.id)];
  return new Set(ids).size === ids.length;
}

async function syncScripts(request: Request, env: Env, userId: string): Promise<Response> {
  const body = await readJson(request);
  if (!body || !Array.isArray(body.scripts) || body.scripts.length > MAX_SCRIPTS ||
      (body.deletions !== undefined && (!Array.isArray(body.deletions) || body.deletions.length > MAX_SCRIPTS))) {
    return json({ success: false, error: "Invalid sync payload; expected bounded scripts and deletions arrays." }, 400);
  }
  const validated = body.scripts.map(validateScript);
  if (validated.some((script) => script === null)) {
    return json({ success: false, error: "Sync contains an invalid or oversized workflow." }, 400);
  }
  const incomingScripts = validated as Array<{ id: string; name: string; version: number; json: string }>;
  const deletions = (body.deletions ?? []).map((raw: unknown) => {
    if (!raw || typeof raw !== "object") return null;
    const item = raw as Record<string, unknown>;
    if (typeof item.id !== "string" || !/^[A-Za-z0-9._:-]{1,128}$/.test(item.id) ||
        !Number.isSafeInteger(item.version) || (item.version as number) < 1) return null;
    return { id: item.id, version: item.version as number };
  });
  if (deletions.some((item) => item === null)) {
    return json({ success: false, error: "Sync contains an invalid deletion tombstone." }, 400);
  }
  const validDeletions = deletions as Array<{ id: string; version: number }>;

  if (!hasUniqueSyncIdentities(incomingScripts, validDeletions)) {
    return json({
      success: false,
      error: "Sync contains duplicate or contradictory workflow identities.",
    }, 400);
  }

  // Preflight all incoming deletes and decide which are still current before any writes.
  // A stale deletion must not create a tombstone alongside a newer live workflow.
  const effectiveDeletions: Array<{ id: string; version: number }> = [];
  for (const deletion of validDeletions) {
    const existingTombstone = await env.DB.prepare(
      "SELECT version FROM deleted_scripts WHERE user_id = ? AND script_id = ?",
    ).bind(userId, deletion.id).first<{ version: number }>();
    const existingScript = await env.DB.prepare(
      "SELECT version FROM scripts WHERE user_id = ? AND script_id = ?",
    ).bind(userId, deletion.id).first<{ version: number }>();
    if (shouldApplyRemoteDeletion(
      deletion.version,
      existingScript?.version ?? null,
      existingTombstone?.version ?? null,
    )) {
      effectiveDeletions.push(deletion);
    }
  }

  // Preflight every incoming workflow before writes. Keep the observed tombstone
  // version so resurrection can be planned into the same D1 batch as all other changes.
  const activeScripts: typeof incomingScripts = [];
  const tombstoneVersionsForScripts = new Map<string, number>();
  for (const script of incomingScripts) {
    const tombstone = await env.DB.prepare(
      "SELECT version FROM deleted_scripts WHERE user_id = ? AND script_id = ?",
    ).bind(userId, script.id).first<{ version: number }>();
    if (tombstone && script.version <= tombstone.version) continue;
    if (tombstone) tombstoneVersionsForScripts.set(script.id, tombstone.version);
    if (await hasVersionConflict(env, userId, script)) {
      const existing = await env.DB.prepare(
        "SELECT script_json FROM scripts WHERE user_id = ? AND script_id = ?",
      ).bind(userId, script.id).first<{ script_json: string }>();
      let remoteScript: unknown = null;
      try { remoteScript = existing ? JSON.parse(existing.script_json) : null; } catch { remoteScript = null; }
      return json({
        success: false,
        error: "Workflow version conflict. Choose which device copy to keep.",
        conflictId: script.id,
        remoteScript,
      }, 409);
    }
    activeScripts.push(script);
  }

  // Apply tombstone upserts/deletions, tombstone removals for explicit resurrection,
  // and live workflow upserts in one D1 batch. D1 batch is transactional: storage failure
  // cannot commit only an early subset of the sync mutation list.
  const statements: D1PreparedStatement[] = [];
  for (const deletion of effectiveDeletions) {
    statements.push(env.DB.prepare(
      `INSERT INTO deleted_scripts (user_id, script_id, version, deleted_at)
       VALUES (?, ?, ?, ?)
       ON CONFLICT(user_id, script_id) DO UPDATE SET
         version = MAX(deleted_scripts.version, excluded.version),
         deleted_at = CASE WHEN excluded.version >= deleted_scripts.version THEN excluded.deleted_at ELSE deleted_scripts.deleted_at END`,
    ).bind(userId, deletion.id, deletion.version, new Date().toISOString()));
    statements.push(env.DB.prepare(
      "DELETE FROM scripts WHERE user_id = ? AND script_id = ? AND version <= ?",
    ).bind(userId, deletion.id, deletion.version));
  }

  for (const script of activeScripts) {
    const tombstoneVersion = tombstoneVersionsForScripts.get(script.id);
    if (tombstoneVersion !== undefined && script.version > tombstoneVersion) {
      statements.push(env.DB.prepare(
        "DELETE FROM deleted_scripts WHERE user_id = ? AND script_id = ?",
      ).bind(userId, script.id));
    }
    statements.push(env.DB.prepare(
      `INSERT INTO scripts (user_id, script_id, name, version, script_json, updated_at)
       VALUES (?, ?, ?, ?, ?, ?)
       ON CONFLICT(user_id, script_id) DO UPDATE SET
         name = excluded.name, version = excluded.version, script_json = excluded.script_json, updated_at = excluded.updated_at
       WHERE excluded.version > scripts.version`,
    ).bind(userId, script.id, script.name, script.version, script.json, new Date().toISOString()));
  }
  if (statements.length) await env.DB.batch(statements);

  // Recheck after writes so a concurrent equal-version write is surfaced as a conflict.
  for (const script of activeScripts) {
    const stored = await env.DB.prepare(
      "SELECT version, script_json FROM scripts WHERE user_id = ? AND script_id = ?",
    ).bind(userId, script.id).first<{ version: number; script_json: string }>();
    const storedDiffers = stored && stored.version === script.version && (() => {
      try { return stableJson(JSON.parse(stored.script_json)) !== script.json; }
      catch { return true; }
    })();
    if (storedDiffers) {
      return json({
        success: false,
        error: "Workflow version conflict detected during sync. Choose which device copy to keep.",
        conflictId: script.id,
        remoteScript: (() => { try { return JSON.parse(stored.script_json); } catch { return null; } })(),
      }, 409);
    }
  }

  const rows = await env.DB.prepare(
    "SELECT script_json FROM scripts WHERE user_id = ? ORDER BY updated_at DESC",
  ).bind(userId).all<{ script_json: string }>();
  const allScripts = (rows.results || []).map((row) => {
    try { return JSON.parse(row.script_json); } catch { return null; }
  }).filter(Boolean);
  const deletedRows = await env.DB.prepare(
    "SELECT script_id, version FROM deleted_scripts WHERE user_id = ? ORDER BY deleted_at DESC",
  ).bind(userId).all<{ script_id: string; version: number }>();
  const allDeletedScripts = (deletedRows.results || []).map((row) => ({ id: row.script_id, version: row.version }));

  // Defensive response normalization for legacy/corrupt rows: never send one identity
  // as both live and deleted. A live version newer than a tombstone wins; otherwise
  // the tombstone wins. This keeps the client from rejecting the entire sync response.
  const tombstoneById = new Map(allDeletedScripts.map((item) => [item.id, item.version]));
  const scripts = allScripts.filter((script: any) => {
    if (!script || typeof script.id !== "string" || !Number.isSafeInteger(script.version)) return true;
    const tombstoneVersion = tombstoneById.get(script.id);
    return tombstoneVersion === undefined || script.version > tombstoneVersion;
  });
  const liveVersionById = new Map<string, number>();
  for (const script of scripts as Array<{ id?: unknown; version?: unknown }>) {
    if (typeof script.id === "string" && Number.isSafeInteger(script.version)) {
      liveVersionById.set(script.id, script.version as number);
    }
  }
  const deletedScripts = allDeletedScripts.filter((item) => {
    const liveVersion = liveVersionById.get(item.id);
    return liveVersion === undefined || liveVersion <= item.version;
  });
  return json({ success: true, scripts, deletedScripts });
}


function decodeBase64Field(value: string): Uint8Array | null {
  if (!/^[A-Za-z0-9+/]+={0,2}$/.test(value) || value.length % 4 !== 0) return null;
  try {
    return Uint8Array.from(atob(value), (char) => char.charCodeAt(0));
  } catch {
    return null;
  }
}

async function getEncryptedVault(env: Env, userId: string): Promise<Response> {
  const row = await env.DB.prepare(
    "SELECT version, salt, iv, ciphertext, aad_version, updated_at FROM user_vaults WHERE user_id = ?",
  ).bind(userId).first<{ version: number; salt: string; iv: string; ciphertext: string; aad_version: number; updated_at: string }>();
  if (!row) return json({ success: true, vault: null });
  return json({
    success: true,
    vault: { version: row.version, salt: row.salt, iv: row.iv, ciphertext: row.ciphertext, aadVersion: row.aad_version, updatedAt: row.updated_at },
  });
}

async function putEncryptedVault(request: Request, env: Env, userId: string): Promise<Response> {
  const body = await readJson(request);
  const version = body?.version;
  const salt = body?.salt;
  const iv = body?.iv;
  const ciphertext = body?.ciphertext;
  const aadVersion = body?.aadVersion ?? 0; // Missing field means legacy pre-AAD ciphertext.
  if (!Number.isSafeInteger(aadVersion) || ![0, 1].includes(aadVersion) || !Number.isSafeInteger(version) || Number(version) < 1 || Number(version) > 2_147_483_647 ||
      typeof salt !== "string" || typeof iv !== "string" || typeof ciphertext !== "string") {
    return json({ success: false, error: "Invalid encrypted vault payload." }, 400);
  }
  const saltBytes = decodeBase64Field(salt);
  const ivBytes = decodeBase64Field(iv);
  const cipherBytes = decodeBase64Field(ciphertext);
  if (!saltBytes || saltBytes.byteLength !== 16 ||
      !ivBytes || ivBytes.byteLength !== 12 ||
      !cipherBytes || cipherBytes.byteLength < 16 || cipherBytes.byteLength > 500_000) {
    return json({ success: false, error: "Invalid encrypted vault payload." }, 400);
  }

  const incomingVersion = Number(version);
  const existing = await env.DB.prepare(
    "SELECT version, salt, iv, ciphertext, aad_version FROM user_vaults WHERE user_id = ?",
  ).bind(userId).first<{ version: number; salt: string; iv: string; ciphertext: string; aad_version: number }>();
  if (existing && incomingVersion <= existing.version) {
    if (incomingVersion === existing.version && existing.salt === salt && existing.iv === iv && existing.ciphertext === ciphertext && existing.aad_version === aadVersion) {
      return json({ success: true, version: existing.version });
    }
    return json({ success: false, error: "Encrypted vault version conflict.", currentVersion: existing.version }, 409);
  }
  const expectedNextVersion = existing ? existing.version + 1 : 1;
  if (incomingVersion !== expectedNextVersion) {
    return json({
      success: false,
      error: "Encrypted vault version must advance exactly once.",
      currentVersion: existing?.version ?? 0,
    }, 409);
  }

  await env.DB.prepare(
    `INSERT INTO user_vaults (user_id, version, salt, iv, ciphertext, aad_version, updated_at)
     VALUES (?, ?, ?, ?, ?, ?, ?)
     ON CONFLICT(user_id) DO UPDATE SET
       version = excluded.version, salt = excluded.salt, iv = excluded.iv,
       ciphertext = excluded.ciphertext, aad_version = excluded.aad_version, updated_at = excluded.updated_at
     WHERE excluded.version > user_vaults.version`,
  ).bind(userId, incomingVersion, salt, iv, ciphertext, aadVersion, new Date().toISOString()).run();

  // Detect a racing write: never report success if another device won the version.
  const stored = await env.DB.prepare(
    "SELECT version, salt, iv, ciphertext, aad_version FROM user_vaults WHERE user_id = ?",
  ).bind(userId).first<{ version: number; salt: string; iv: string; ciphertext: string; aad_version: number }>();
  if (!stored || stored.version !== incomingVersion || stored.salt !== salt ||
      stored.iv !== iv || stored.ciphertext !== ciphertext || stored.aad_version !== aadVersion) {
    return json({ success: false, error: "Encrypted vault version conflict.", currentVersion: stored?.version ?? 0 }, 409);
  }
  return json({ success: true, version: incomingVersion });
}


export function tiktokOAuthConfigurationIsValid(env: Env): boolean {
  if (typeof env.TIKTOK_CLIENT_KEY !== "string" || env.TIKTOK_CLIENT_KEY.trim().length < 6 ||
      /(?:change[-_ ]?me|placeholder|your[-_ ]?|example|test[-_ ]?secret)/i.test(env.TIKTOK_CLIENT_KEY) ||
      typeof env.TIKTOK_CLIENT_SECRET !== "string" || env.TIKTOK_CLIENT_SECRET.trim().length < 16 ||
      /(?:change[-_ ]?me|placeholder|your[-_ ]?|example|test[-_ ]?secret)/i.test(env.TIKTOK_CLIENT_SECRET) ||
      typeof env.TIKTOK_REDIRECT_URI !== "string") return false;
  try {
    const uri = new URL(env.TIKTOK_REDIRECT_URI);
    return uri.protocol === "https:" && !!uri.hostname && !uri.username && !uri.password &&
      !uri.search && !uri.hash && !uri.port && uri.pathname === "/oauth/tiktok/callback";
  } catch { return false; }
}

/** TikTok Android PKCE uses a hex-encoded SHA-256 challenge, not Base64URL. */
export async function tiktokPkceChallenge(verifier: string): Promise<string> {
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(verifier)));
  return Array.from(digest, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

function randomToken(bytes = 32): string {
  return base64url(crypto.getRandomValues(new Uint8Array(bytes)));
}

async function tiktokClaimKey(env: Env): Promise<CryptoKey> {
  const digest = await crypto.subtle.digest("SHA-256", encoder.encode(env.AUTH_SECRET));
  return crypto.subtle.importKey("raw", digest, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
}

async function encryptTiktokClaim(
  env: Env, userId: string, claimCode: string, payload: Record<string, unknown>,
): Promise<{ iv: string; ciphertext: string }> {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const additionalData = encoder.encode("tiktok-oauth-claim:" + userId + ":" + claimCode);
  const ciphertext = new Uint8Array(await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, additionalData },
    await tiktokClaimKey(env),
    encoder.encode(JSON.stringify(payload)),
  ));
  return { iv: base64url(iv), ciphertext: base64url(ciphertext) };
}

async function decryptTiktokClaim(
  env: Env, userId: string, claimCode: string, ivValue: string, ciphertextValue: string,
): Promise<Record<string, unknown> | null> {
  try {
    const iv = decodeBase64url(ivValue);
    const ciphertext = decodeBase64url(ciphertextValue);
    if (iv.byteLength !== 12 || ciphertext.byteLength < 16 || ciphertext.byteLength > 16_384) return null;
    const plaintext = await crypto.subtle.decrypt(
      { name: "AES-GCM", iv, additionalData: encoder.encode("tiktok-oauth-claim:" + userId + ":" + claimCode) },
      await tiktokClaimKey(env),
      ciphertext,
    );
    const value = JSON.parse(new TextDecoder().decode(plaintext));
    return value && typeof value === "object" && !Array.isArray(value) ? value as Record<string, unknown> : null;
  } catch {
    return null;
  }
}

async function startTikTokOAuth(request: Request, env: Env, userId: string): Promise<Response> {
  if (!tiktokOAuthConfigurationIsValid(env)) {
    return json({ success: false, error: "TikTok OAuth is not configured on this backend." }, 503);
  }
  const body = await readJson(request);
  const state = body?.state;
  const verifier = body?.codeVerifier;
  if (typeof state !== "string" || !/^[A-Za-z0-9_-]{32,128}$/.test(state) ||
      typeof verifier !== "string" || !/^[A-Za-z0-9._~-]{43,128}$/.test(verifier)) {
    return json({ success: false, error: "Invalid TikTok OAuth request." }, 400);
  }
  const now = Math.floor(Date.now() / 1000);
  await env.DB.prepare("DELETE FROM tiktok_oauth_states WHERE expires_at <= ?").bind(now).run();
  await env.DB.prepare("DELETE FROM tiktok_oauth_claims WHERE expires_at <= ?").bind(now).run();
  const encryptedVerifier = await encryptTiktokClaim(env, userId, state, { code_verifier: verifier });
  try {
    await env.DB.prepare(
      "INSERT INTO tiktok_oauth_states (state, user_id, verifier_iv, verifier_ciphertext, created_at, expires_at) VALUES (?, ?, ?, ?, ?, ?)",
    ).bind(state, userId, encryptedVerifier.iv, encryptedVerifier.ciphertext, new Date().toISOString(), now + 600).run();
  } catch {
    return json({ success: false, error: "Could not start TikTok authorization. Try again." }, 409);
  }
  const challenge = await tiktokPkceChallenge(verifier);
  const authorize = new URL("https://www.tiktok.com/v2/auth/authorize/");
  authorize.searchParams.set("client_key", env.TIKTOK_CLIENT_KEY!);
  authorize.searchParams.set("response_type", "code");
  authorize.searchParams.set("scope", "user.info.basic,video.publish");
  authorize.searchParams.set("redirect_uri", env.TIKTOK_REDIRECT_URI!);
  authorize.searchParams.set("state", state);
  authorize.searchParams.set("code_challenge", challenge);
  authorize.searchParams.set("code_challenge_method", "S256");
  return json({ success: true, authUrl: authorize.toString(), clientKey: env.TIKTOK_CLIENT_KEY, redirectUri: env.TIKTOK_REDIRECT_URI });
}

function tiktokAppRedirect(params: Record<string, string>): Response {
  const target = new URL("aiautomationhub://oauth/tiktok");
  for (const [key, value] of Object.entries(params)) target.searchParams.set(key, value);
  return new Response(null, {
    status: 302,
    headers: { location: target.toString(), "cache-control": "no-store", "referrer-policy": "no-referrer" },
  });
}

async function completeTikTokOAuthCallback(request: Request, env: Env): Promise<Response> {
  if (!authConfigurationIsValid(env) || !tiktokOAuthConfigurationIsValid(env)) {
    return new Response("TikTok authorization is not configured. Return to AI Automation Hub and check backend settings.", {
      status: 503, headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "no-store" },
    });
  }
  const url = new URL(request.url);
  const configuredRedirect = new URL(env.TIKTOK_REDIRECT_URI!);
  if (url.origin !== configuredRedirect.origin || url.pathname !== configuredRedirect.pathname) {
    return new Response("Invalid TikTok callback endpoint.", {
      status: 400, headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "no-store" },
    });
  }
  const state = url.searchParams.get("state") || "";
  const code = url.searchParams.get("code") || "";
  const providerError = url.searchParams.get("error");
  if (!/^[A-Za-z0-9_-]{32,128}$/.test(state)) return tiktokAppRedirect({ error: "invalid_state" });
  // Atomically consume the callback state before exchanging the one-time provider code.
  // SELECT followed by DELETE would let concurrent callback requests race the exchange.
  const callbackNow = Math.floor(Date.now() / 1000);
  const row = await env.DB.prepare(
    "DELETE FROM tiktok_oauth_states WHERE state = ? AND expires_at > ? RETURNING user_id, verifier_iv, verifier_ciphertext, expires_at",
  ).bind(state, callbackNow).first<{ user_id: string; verifier_iv: string; verifier_ciphertext: string; expires_at: number }>();
  if (!row) {
    return tiktokAppRedirect({ error: "expired", state });
  }
  if (providerError || code.length < 8 || code.length > 4096) {
    await env.DB.prepare("DELETE FROM tiktok_oauth_states WHERE state = ?").bind(state).run();
    return tiktokAppRedirect({ error: "denied", state });
  }

  const verifierPayload = await decryptTiktokClaim(env, row.user_id, state, row.verifier_iv, row.verifier_ciphertext);
  const codeVerifier = verifierPayload?.code_verifier;
  if (typeof codeVerifier !== "string" || !/^[A-Za-z0-9._~-]{43,128}$/.test(codeVerifier)) {
    await env.DB.prepare("DELETE FROM tiktok_oauth_states WHERE state = ?").bind(state).run();
    return tiktokAppRedirect({ error: "invalid_state", state });
  }
  const form = new URLSearchParams({
    client_key: env.TIKTOK_CLIENT_KEY!,
    client_secret: env.TIKTOK_CLIENT_SECRET!,
    code,
    grant_type: "authorization_code",
    redirect_uri: env.TIKTOK_REDIRECT_URI!,
    code_verifier: codeVerifier,
  });
  let tokenResponse: Response;
  try {
    tokenResponse = await fetch("https://open.tiktokapis.com/v2/oauth/token/", {
      method: "POST",
      headers: { "content-type": "application/x-www-form-urlencoded", "cache-control": "no-cache" },
      body: form.toString(),
      redirect: "error",
    });
  } catch {
    await env.DB.prepare("DELETE FROM tiktok_oauth_states WHERE state = ?").bind(state).run();
    return tiktokAppRedirect({ error: "exchange_failed", state });
  }
  const tokenBody = await tokenResponse.json().catch(() => null) as Record<string, unknown> | null;
  const accessToken = tokenBody?.access_token;
  const refreshToken = tokenBody?.refresh_token;
  const openId = tokenBody?.open_id;
  if (!tokenResponse.ok || typeof accessToken !== "string" || !accessToken ||
      typeof refreshToken !== "string" || !refreshToken) {
    await env.DB.prepare("DELETE FROM tiktok_oauth_states WHERE state = ?").bind(state).run();
    return tiktokAppRedirect({ error: "exchange_failed", state });
  }

  const claimCode = randomToken(32);
  const encrypted = await encryptTiktokClaim(env, row.user_id, claimCode, {
    state,
    access_token: accessToken,
    refresh_token: refreshToken,
    open_id: typeof openId === "string" ? openId : "",
    scope: typeof tokenBody.scope === "string" ? tokenBody.scope : "",
    expires_in: Number(tokenBody.expires_in) || 0,
    refresh_expires_in: Number(tokenBody.refresh_expires_in) || 0,
    token_type: typeof tokenBody.token_type === "string" ? tokenBody.token_type : "Bearer",
  });
  const now = Math.floor(Date.now() / 1000);
  await env.DB.prepare(
    "INSERT INTO tiktok_oauth_claims (claim_code, user_id, iv, ciphertext, created_at, expires_at) VALUES (?, ?, ?, ?, ?, ?)",
  ).bind(claimCode, row.user_id, encrypted.iv, encrypted.ciphertext, new Date().toISOString(), now + 180).run();
  await env.DB.prepare("DELETE FROM tiktok_oauth_states WHERE state = ?").bind(state).run();
  return tiktokAppRedirect({ claim: claimCode, state });
}


async function exchangeTikTokOAuthCode(request: Request, env: Env, userId: string): Promise<Response> {
  if (!tiktokOAuthConfigurationIsValid(env)) {
    return json({ success: false, error: "TikTok OAuth is not configured on this backend." }, 503);
  }
  const body = await readJson(request);
  const state = body?.state;
  const code = body?.code;
  if (typeof state !== "string" || !/^[A-Za-z0-9_-]{32,128}$/.test(state) ||
      typeof code !== "string" || code.length < 8 || code.length > 4096) {
    return json({ success: false, error: "Invalid TikTok authorization response." }, 400);
  }
  // Consume the state in one SQL operation so two concurrent exchanges cannot both
  // pass the SELECT/DELETE gap and attempt to exchange the same authorization code.
  const now = Math.floor(Date.now() / 1000);
  const row = await env.DB.prepare(
    "DELETE FROM tiktok_oauth_states WHERE state = ? AND user_id = ? AND expires_at > ? RETURNING user_id, verifier_iv, verifier_ciphertext, expires_at",
  ).bind(state, userId, now).first<{ user_id: string; verifier_iv: string; verifier_ciphertext: string; expires_at: number }>();
  if (!row) {
    return json({ success: false, error: "TikTok authorization state expired or already consumed. Start again." }, 410);
  }
  const verifierPayload = await decryptTiktokClaim(env, row.user_id, state, row.verifier_iv, row.verifier_ciphertext);
  const codeVerifier = verifierPayload?.code_verifier;
  if (typeof codeVerifier !== "string" || !/^[A-Za-z0-9._~-]{43,128}$/.test(codeVerifier)) {
    await env.DB.prepare("DELETE FROM tiktok_oauth_states WHERE state = ?").bind(state).run();
    return json({ success: false, error: "TikTok authorization state invalid." }, 403);
  }
  const form = new URLSearchParams({
    client_key: env.TIKTOK_CLIENT_KEY!,
    client_secret: env.TIKTOK_CLIENT_SECRET!,
    code,
    grant_type: "authorization_code",
    redirect_uri: env.TIKTOK_REDIRECT_URI!,
    code_verifier: codeVerifier,
  });
  let tokenResponse: Response;
  try {
    tokenResponse = await fetch("https://open.tiktokapis.com/v2/oauth/token/", {
      method: "POST",
      headers: { "content-type": "application/x-www-form-urlencoded", "cache-control": "no-cache" },
      body: form.toString(),
      redirect: "error",
    });
  } catch {
    return json({ success: false, error: "TikTok token exchange failed." }, 502);
  }
  const tokenBody = await tokenResponse.json().catch(() => null) as Record<string, unknown> | null;
  const accessToken = tokenBody?.access_token;
  const refreshToken = tokenBody?.refresh_token;
  if (!tokenResponse.ok || typeof accessToken !== "string" || !accessToken ||
      typeof refreshToken !== "string" || !refreshToken) {
    return json({ success: false, error: "TikTok token exchange failed." }, 502);
  }
  if (!(await bindTikTokRefreshToken(env, userId, refreshToken))) {
    return json({ success: false, error: "Could not securely bind TikTok to this Hub account. Authorize again." }, 503);
  }
  return json({
    success: true,
    access_token: accessToken,
    refresh_token: refreshToken,
    open_id: typeof tokenBody.open_id === "string" ? tokenBody.open_id : "",
    scope: typeof tokenBody.scope === "string" ? tokenBody.scope : "",
    expires_in: Number(tokenBody.expires_in) || 0,
    refresh_expires_in: Number(tokenBody.refresh_expires_in) || 0,
    token_type: typeof tokenBody.token_type === "string" ? tokenBody.token_type : "Bearer",
  });
}

async function hashTikTokRefreshToken(refreshToken: string): Promise<string> {
  return base64url(new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(refreshToken))));
}

/** Keep only a one-way token fingerprint server-side to bind refresh to its Hub account. */
async function bindTikTokRefreshToken(env: Env, userId: string, refreshToken: string): Promise<boolean> {
  try {
    const hash = await hashTikTokRefreshToken(refreshToken);
    await env.DB.prepare(
      `INSERT INTO tiktok_user_tokens (user_id, refresh_token_hash, updated_at)
       VALUES (?, ?, ?)
       ON CONFLICT(user_id) DO UPDATE SET
         refresh_token_hash = excluded.refresh_token_hash,
         updated_at = excluded.updated_at`,
    ).bind(userId, hash, new Date().toISOString()).run();
    return true;
  } catch {
    return false;
  }
}

async function claimTikTokOAuth(request: Request, env: Env, userId: string): Promise<Response> {
  const body = await readJson(request);
  const claimCode = body?.claimCode;
  const state = body?.state;
  if (typeof claimCode !== "string" || !/^[A-Za-z0-9_-]{32,128}$/.test(claimCode) ||
      typeof state !== "string" || !/^[A-Za-z0-9_-]{32,128}$/.test(state)) {
    return json({ success: false, error: "Invalid TikTok claim." }, 400);
  }
  const row = await env.DB.prepare(
    "SELECT iv, ciphertext, expires_at FROM tiktok_oauth_claims WHERE claim_code = ? AND user_id = ?",
  ).bind(claimCode, userId).first<{ iv: string; ciphertext: string; expires_at: number }>();
  if (!row || row.expires_at <= Math.floor(Date.now() / 1000)) {
    if (row) await env.DB.prepare("DELETE FROM tiktok_oauth_claims WHERE claim_code = ?").bind(claimCode).run();
    return json({ success: false, error: "TikTok authorization result expired. Start again." }, 410);
  }
  const payload = await decryptTiktokClaim(env, userId, claimCode, row.iv, row.ciphertext);
  if (!payload || typeof payload.state !== "string" ||
      !constantTimeEqual(encoder.encode(payload.state), encoder.encode(state))) {
    return json({ success: false, error: "TikTok authorization state mismatch." }, 403);
  }
  // Consume atomically after state validation. A SELECT followed by DELETE permits
  // two concurrent requests to both receive the same one-time OAuth token payload.
  const consumed = await env.DB.prepare(
    "DELETE FROM tiktok_oauth_claims WHERE claim_code = ? AND user_id = ? AND ciphertext = ? AND expires_at > ? RETURNING claim_code",
  ).bind(claimCode, userId, row.ciphertext, Math.floor(Date.now() / 1000)).first<{ claim_code: string }>();
  if (!consumed) {
    return json({ success: false, error: "TikTok authorization result was already consumed or expired." }, 410);
  }
  if (typeof payload.refresh_token !== "string" || !payload.refresh_token ||
      !(await bindTikTokRefreshToken(env, userId, payload.refresh_token))) {
    return json({ success: false, error: "Could not securely bind TikTok to this Hub account. Authorize again." }, 503);
  }
  return json({
    success: true,
    access_token: payload.access_token,
    refresh_token: payload.refresh_token,
    open_id: payload.open_id,
    scope: payload.scope,
    expires_in: payload.expires_in,
    refresh_expires_in: payload.refresh_expires_in,
    token_type: payload.token_type,
  });
}

async function refreshTikTokOAuth(request: Request, env: Env, userId: string): Promise<Response> {
  if (!tiktokOAuthConfigurationIsValid(env)) {
    return json({ success: false, error: "TikTok OAuth is not configured on this backend." }, 503);
  }
  const body = await readJson(request);
  const refreshToken = body?.refreshToken;
  if (typeof refreshToken !== "string" || refreshToken.length < 16 || refreshToken.length > 8192) {
    return json({ success: false, error: "Invalid TikTok refresh request." }, 400);
  }
  const suppliedHash = await hashTikTokRefreshToken(refreshToken);
  const binding = await env.DB.prepare(
    "SELECT refresh_token_hash FROM tiktok_user_tokens WHERE user_id = ?",
  ).bind(userId).first<{ refresh_token_hash: string }>();
  if (!binding || !constantTimeEqual(encoder.encode(binding.refresh_token_hash), encoder.encode(suppliedHash))) {
    return json({ success: false, error: "TikTok refresh token is not bound to this Hub account. Authorize TikTok again." }, 403);
  }
  const form = new URLSearchParams({
    client_key: env.TIKTOK_CLIENT_KEY!,
    client_secret: env.TIKTOK_CLIENT_SECRET!,
    grant_type: "refresh_token",
    refresh_token: refreshToken,
  });
  let response: Response;
  try {
    response = await fetch("https://open.tiktokapis.com/v2/oauth/token/", {
      method: "POST",
      headers: { "content-type": "application/x-www-form-urlencoded", "cache-control": "no-cache" },
      body: form.toString(),
      redirect: "error",
    });
  } catch {
    return json({ success: false, error: "TikTok token refresh failed." }, 502);
  }
  const data = await response.json().catch(() => null) as Record<string, unknown> | null;
  if (!response.ok || typeof data?.access_token !== "string" ||
      typeof data.refresh_token !== "string" || !data.access_token || !data.refresh_token) {
    return json({ success: false, error: "TikTok token refresh failed." }, response.status >= 400 && response.status < 500 ? response.status : 502);
  }
  const rotatedHash = await hashTikTokRefreshToken(data.refresh_token);
  const rotated = await env.DB.prepare(
    "UPDATE tiktok_user_tokens SET refresh_token_hash = ?, updated_at = ? WHERE user_id = ? AND refresh_token_hash = ? RETURNING user_id",
  ).bind(rotatedHash, new Date().toISOString(), userId, suppliedHash).first<{ user_id: string }>();
  if (!rotated) {
    return json({ success: false, error: "TikTok token was refreshed concurrently. Authorize again if refresh keeps failing." }, 409);
  }
  return json({
    success: true,
    access_token: data.access_token,
    refresh_token: data.refresh_token,
    open_id: typeof data.open_id === "string" ? data.open_id : "",
    scope: typeof data.scope === "string" ? data.scope : "",
    expires_in: Number(data.expires_in) || 0,
    refresh_expires_in: Number(data.refresh_expires_in) || 0,
    token_type: typeof data.token_type === "string" ? data.token_type : "Bearer",
  });
}

const REQUIRED_TABLES = ["users", "scripts", "deleted_scripts", "auth_rate_limits", "user_vaults", "tiktok_oauth_states", "tiktok_oauth_claims", "tiktok_user_tokens"] as const;

/** Verify all schema migrations have been applied without exposing schema details publicly. */
async function databaseSchemaIsReady(env: Env): Promise<boolean> {
  try {
    const result = await env.DB.prepare(
      "SELECT name FROM sqlite_master WHERE type = 'table' AND name IN (?, ?, ?, ?, ?, ?, ?, ?)",
    ).bind(...REQUIRED_TABLES).all<{ name: string }>();
    const names = new Set((result.results || []).map((row) => row.name));
    if (!REQUIRED_TABLES.every((name) => names.has(name))) return false;
    // A table can exist while an incremental migration is missing. Validate the
    // vault marker column specifically because restore correctness depends on it.
    const vaultColumn = await env.DB.prepare("SELECT aad_version FROM user_vaults LIMIT 0").all();
    return vaultColumn.success !== false;
  } catch {
    return false;
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    // This API is consumed by the native Android client; it does not need browser CORS.
    // Do not advertise wildcard cross-origin access to authenticated account data.
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: { "cache-control": "no-store" } });
    }
    let response: Response;
    try {
      if (request.method === "GET" && url.pathname === "/health") {
        if ((env as Env & { ENVIRONMENT?: string }).ENVIRONMENT === "staging" && authConfigurationIsValid(env)) {
          const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(env.AUTH_SECRET)));
          console.info("Staging auth secret fingerprint", Array.from(digest).map(v => v.toString(16).padStart(2, "0")).join("").slice(0, 12));
        }
        // A live Worker is not enough: the Android client also needs the configured
        // signing secret and every migrated table. Keep details private in public health.
        if (!authConfigurationIsValid(env) || !(await databaseSchemaIsReady(env))) {
          response = json({ success: false, error: "Backend is not configured correctly." }, 503);
        } else {
          response = json({ success: true, service: "ai-automation-hub-backend", version: 1 });
        }
      } else if (
        (url.pathname === "/auth/register" || url.pathname === "/auth/login" ||
         url.pathname === "/auth/sync" || url.pathname === "/auth/vault" || url.pathname === "/api/v1/scripts" ||
         url.pathname === "/oauth/tiktok/start" || url.pathname === "/oauth/tiktok/exchange" || url.pathname === "/oauth/tiktok/claim" ||
         url.pathname === "/oauth/tiktok/refresh" || url.pathname === "/oauth/tiktok/callback") &&
        !authConfigurationIsValid(env)
      ) {
        response = json({ success: false, error: "Authentication service is not configured securely." }, 503);
      } else if (request.method === "POST" && url.pathname === "/oauth/tiktok/start") {
        const userId = await authorizedUser(request, env);
        response = !userId
          ? json({ success: false, error: "Unauthorized" }, 401)
          : await rateLimitExceeded(request, env, "tiktok-oauth")
            ? json({ success: false, error: "Too many TikTok OAuth requests. Try again later." }, 429)
            : await startTikTokOAuth(request, env, userId);
      } else if (request.method === "GET" && url.pathname === "/oauth/tiktok/callback") {
        response = await rateLimitExceeded(request, env, "tiktok-callback")
          ? new Response("Too many authorization attempts. Return to the app and try again later.", {
              status: 429, headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "no-store" },
            })
          : await completeTikTokOAuthCallback(request, env);
      } else if (request.method === "POST" && url.pathname === "/oauth/tiktok/exchange") {
        const userId = await authorizedUser(request, env);
        response = !userId
          ? json({ success: false, error: "Unauthorized" }, 401)
          : await rateLimitExceeded(request, env, "tiktok-oauth-exchange")
            ? json({ success: false, error: "Too many TikTok OAuth exchanges." }, 429)
            : await exchangeTikTokOAuthCode(request, env, userId);
      } else if (request.method === "POST" && url.pathname === "/oauth/tiktok/claim") {
        const userId = await authorizedUser(request, env);
        response = !userId
          ? json({ success: false, error: "Unauthorized" }, 401)
          : await rateLimitExceeded(request, env, "tiktok-oauth-claim")
            ? json({ success: false, error: "Too many TikTok claim attempts." }, 429)
            : await claimTikTokOAuth(request, env, userId);
      } else if (request.method === "POST" && url.pathname === "/oauth/tiktok/refresh") {
        const userId = await authorizedUser(request, env);
        response = !userId
          ? json({ success: false, error: "Unauthorized" }, 401)
          : await rateLimitExceeded(request, env, "tiktok-oauth-refresh")
            ? json({ success: false, error: "Too many TikTok refresh attempts." }, 429)
: await refreshTikTokOAuth(request, env, userId);
      } else if (request.method === "POST" && url.pathname === "/auth/register") {
        response = await rateLimitExceeded(request, env, "register")
          ? json({ success: false, error: "Too many account requests. Try again in 15 minutes." }, 429)
          : await register(request, env);
      } else if (request.method === "POST" && url.pathname === "/auth/login") {
        response = await rateLimitExceeded(request, env, "login")
          ? json({ success: false, error: "Too many login attempts. Try again in 15 minutes." }, 429)
          : await login(request, env);
      } else if (url.pathname === "/auth/vault" && (request.method === "GET" || request.method === "PUT")) {
        const userId = await authorizedUser(request, env);
        if (!userId) response = json({ success: false, error: "Unauthorized" }, 401);
        else response = request.method === "GET"
          ? await getEncryptedVault(env, userId)
          : await putEncryptedVault(request, env, userId);
      } else if (request.method === "POST" && url.pathname === "/auth/sync") {
        const userId = await authorizedUser(request, env);
        response = userId ? await syncScripts(request, env, userId) : json({ success: false, error: "Unauthorized" }, 401);
      } else if (request.method === "GET" && url.pathname === "/api/v1/scripts") {
        const userId = await authorizedUser(request, env);
        if (!userId) response = json({ success: false, error: "Unauthorized" }, 401);
        else {
          const rows = await env.DB.prepare(
            "SELECT script_json FROM scripts WHERE user_id = ? ORDER BY updated_at DESC",
          ).bind(userId).all<{ script_json: string }>();
          // A single damaged legacy row must not take down the entire workflow list.
          const scripts = (rows.results || [])
            .map((row) => parseStoredWorkflow(row.script_json))
            .filter((script): script is Record<string, unknown> => script !== null);
          response = json({ success: true, scripts });
        }
      } else if (request.method === "POST" && url.pathname === "/api/v1/scripts") {
        const userId = await authorizedUser(request, env);
        if (!userId) response = json({ success: false, error: "Unauthorized" }, 401);
        else {
          const body = await readJson(request);
          const script = validateScript(body?.script);
          if (!script) response = json({ success: false, error: "Invalid workflow payload." }, 400);
          else if (await hasDeletionConflict(env, userId, script)) {
            response = json({
              success: false,
              error: "Workflow was deleted on another device. Create a new workflow or restore it with a higher version.",
              conflictId: script.id,
            }, 409);
          } else if (await hasNewerWorkflowVersion(env, userId, script)) {
            response = json({
              success: false,
              error: "A newer workflow version already exists on the server. Sync before saving this copy.",
              conflictId: script.id,
            }, 409);
          } else if (await hasVersionConflict(env, userId, script)) {
            response = json({
              success: false,
              error: "Workflow version conflict. Keep both device copies and resolve the edits before saving again.",
              conflictId: script.id,
            }, 409);
          } else {
            await env.DB.prepare(
              `INSERT INTO scripts (user_id, script_id, name, version, script_json, updated_at)
               VALUES (?, ?, ?, ?, ?, ?)
               ON CONFLICT(user_id,script_id) DO UPDATE SET
                 name = excluded.name, version = excluded.version, script_json = excluded.script_json, updated_at = excluded.updated_at
               WHERE excluded.version > scripts.version`,
            ).bind(userId, script.id, script.name, script.version, script.json, new Date().toISOString()).run();
            // Re-read after the conditional upsert: another device may have advanced
            // the row between preflight and mutation. Never report success for a stale save.
            if (await hasNewerWorkflowVersion(env, userId, script)) {
              response = json({
                success: false,
                error: "A newer workflow version won the concurrent save. Sync before retrying.",
                conflictId: script.id,
              }, 409);
            } else {
              await env.DB.prepare(
                "DELETE FROM deleted_scripts WHERE user_id = ? AND script_id = ? AND version < ?",
              ).bind(userId, script.id, script.version).run();
              response = json({ success: true });
            }
          }
        }
      } else {
        response = json({ success: false, error: "Not found" }, 404);
      }
    } catch (error) {
      // Keep the public error generic, but retain a bounded diagnostic in Worker logs.
      const message = error instanceof Error ? error.message.slice(0, 300) : "Unknown runtime error";
      console.error("Account API request failed", { path: url.pathname, error: message });
      response = json({ success: false, error: "Internal server error" }, 500);
    }
    return response;
  },
};
