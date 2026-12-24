import test from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import worker, { authConfigurationIsValid, containsInlineWorkflowCredential, hasUniqueSyncIdentities, shouldApplyRemoteDeletion, validateScript, tiktokOAuthConfigurationIsValid, tiktokPkceChallenge, verifyToken, isStaleWorkflowWrite } from "../src/index.ts";

test("rejects missing, short, low-diversity and whitespace-padded auth secrets", () => {
  assert.equal(authConfigurationIsValid({ AUTH_SECRET: "" }), false);
  assert.equal(authConfigurationIsValid({ AUTH_SECRET: "short" }), false);
  assert.equal(authConfigurationIsValid({ AUTH_SECRET: "A".repeat(64) }), false);
  assert.equal(authConfigurationIsValid({ AUTH_SECRET: "aB3! ".repeat(8) }), false);
});

test("accepts a sufficiently long, diverse, unpadded auth secret", () => {
  assert.equal(authConfigurationIsValid({
    AUTH_SECRET: "Q8!mZ4#rV2@pL9$xT6^wN3&bK7*eH5?s",
  }), true);
});

function tokenPart(value) {
  return Buffer.from(JSON.stringify(value)).toString("base64url");
}

async function signedTestToken(secret, claims, header = { alg: "HS256", typ: "JWT" }) {
  const input = tokenPart(header) + "." + tokenPart(claims);
  const key = await crypto.subtle.importKey(
    "raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"],
  );
  const signature = new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(input)));
  return input + "." + Buffer.from(signature).toString("base64url");
}

const TEST_AUTH_SECRET = "Q8!mZ4#rV2@pL9$xT6^wN3&bK7*eH5?s";

function workflowWriteEnv(initialScripts = [], hooks = {}) {
  const scripts = new Map();
  const tombstones = new Map();
  for (const { userId = "user-a", script } of initialScripts) {
    const validated = validateScript(script);
    assert.ok(validated, "test fixture must be a valid workflow");
    scripts.set(`${userId}:${script.id}`, {
      user_id: userId,
      script_id: script.id,
      name: validated.name,
      version: validated.version,
      script_json: validated.json,
      updated_at: "fixture",
    });
  }

  return {
    env: {
      AUTH_SECRET: TEST_AUTH_SECRET,
      DB: {
        prepare(sql) {
          return {
            bind(...args) {
              return {
                async first() {
                  if (sql.includes("SELECT id FROM users")) {
                    const userId = args[0];
                    return userId === "user-a" || userId === "user-b" ? { id: userId } : null;
                  }
                  if (sql.includes("FROM deleted_scripts") && sql.includes("SELECT version")) {
                    const row = tombstones.get(`${args[0]}:${args[1]}`);
                    return row ? { version: row.version } : null;
                  }
                  if (sql.includes("FROM scripts") && sql.includes("SELECT version, script_json")) {
                    const row = scripts.get(`${args[0]}:${args[1]}`);
                    return row ? { version: row.version, script_json: row.script_json } : null;
                  }
                  if (sql.includes("FROM scripts") && sql.includes("SELECT version")) {
                    const row = scripts.get(`${args[0]}:${args[1]}`);
                    return row ? { version: row.version } : null;
                  }
                  throw new Error(`Unexpected test SQL first(): ${sql}`);
                },
                async all() {
                  if (sql.includes("SELECT script_json FROM scripts")) {
                    assert.match(sql, /WHERE user_id = \?/);
                    const userId = args[0];
                    return {
                      results: [...scripts.values()]
                        .filter((row) => row.user_id === userId)
                        .map((row) => ({ script_json: row.script_json })),
                    };
                  }
                  throw new Error(`Unexpected test SQL all(): ${sql}`);
                },
                async run() {
                  if (sql.includes("INSERT INTO scripts")) {
                    const [userId, id, name, version, scriptJson, updatedAt] = args;
                    hooks.beforeScriptInsert?.({ scripts, args });
                    const key = `${userId}:${id}`;
                    const current = scripts.get(key);
                    if (!current || version > current.version) {
                      scripts.set(key, {
                        user_id: userId, script_id: id, name, version,
                        script_json: scriptJson, updated_at: updatedAt,
                      });
                    }
                    return { success: true };
                  }
                  if (sql.includes("DELETE FROM deleted_scripts")) {
                    const [userId, id, version] = args;
                    const key = `${userId}:${id}`;
                    const current = tombstones.get(key);
                    if (current && current.version < version) tombstones.delete(key);
                    return { success: true };
                  }
                  throw new Error(`Unexpected test SQL run(): ${sql}`);
                },
              };
            },
          };
        },
      },
    },
    scripts,
    tombstones,
  };
}

async function postSingleWorkflow(env, script) {
  const now = Math.floor(Date.now() / 1000);
  const token = await signedTestToken(TEST_AUTH_SECRET, { sub: "user-a", exp: now + 300 });
  return worker.fetch(new Request("https://worker.example/api/v1/scripts", {
    method: "POST",
    headers: {
      authorization: `Bearer ${token}`,
      "content-type": "application/json",
    },
    body: JSON.stringify({ script }),
  }), env);
}

async function getScriptsAsUser(env, userId) {
  const now = Math.floor(Date.now() / 1000);
  const token = await signedTestToken(TEST_AUTH_SECRET, { sub: userId, exp: now + 300 });
  return worker.fetch(new Request("https://worker.example/api/v1/scripts", {
    method: "GET",
    headers: { authorization: `Bearer ${token}` },
  }), env);
}

test("JWT verifier rejects future activation/issue times and excessive token lifetimes", async () => {
  const secret = "Q8!mZ4#rV2@pL9$xT6^wN3&bK7*eH5?s";
  const now = Math.floor(Date.now() / 1000);
  const valid = await signedTestToken(secret, { sub: "user-a", exp: now + 300 });
  assert.equal((await verifyToken(valid, secret))?.sub, "user-a");

  const invalidClaims = [
    { sub: "user-a", exp: now + 300, nbf: now + 3600 },
    { sub: "user-a", exp: now + 300, iat: now + 3600 },
    { sub: "user-a", exp: now + 31 * 24 * 60 * 60 },
    { sub: "user-a", exp: now + 300, iat: now - 31 * 24 * 60 * 60 },
    { sub: "user-a", exp: now + 300, nbf: "later" },
  ];
  for (const claims of invalidClaims) {
    assert.equal(await verifyToken(await signedTestToken(secret, claims), secret), null);
  }
});


test("JWT verifier pins HS256 and rejects unsupported token headers", async () => {
  const secret = "Q8!mZ4#rV2@pL9$xT6^wN3&bK7*eH5?s";
  const now = Math.floor(Date.now() / 1000);
  const claims = { sub: "user-a", exp: now + 300 };

  for (const header of [
    { alg: "none", typ: "JWT" },
    { alg: "HS384", typ: "JWT" },
    { typ: "JWT" },
    { alg: "HS256", typ: "application/json" },
  ]) {
    const token = await signedTestToken(secret, claims, header);
    assert.equal(await verifyToken(token, secret), null, `unexpectedly accepted header ${JSON.stringify(header)}`);
  }

  assert.equal((await verifyToken(await signedTestToken(secret, claims, { alg: "HS256" }), secret))?.sub, "user-a");
});


test("TikTok OAuth requires server-side credentials and an HTTPS callback URI", () => {
  assert.equal(tiktokOAuthConfigurationIsValid({ AUTH_SECRET: "x".repeat(40) }), false);
  assert.equal(tiktokOAuthConfigurationIsValid({
    AUTH_SECRET: "x".repeat(40),
    TIKTOK_CLIENT_KEY: "client-key-123",
    TIKTOK_CLIENT_SECRET: "client-secret-123456",
    TIKTOK_REDIRECT_URI: "http://worker.example/oauth/tiktok/callback",
  }), false);
  assert.equal(tiktokOAuthConfigurationIsValid({
    AUTH_SECRET: "x".repeat(40),
    TIKTOK_CLIENT_KEY: "client-key-123",
    TIKTOK_CLIENT_SECRET: "client-secret-123456",
    TIKTOK_REDIRECT_URI: "https://worker.example/oauth/tiktok/callback",
  }), true);
  assert.equal(tiktokOAuthConfigurationIsValid({
    AUTH_SECRET: "x".repeat(40),
    TIKTOK_CLIENT_KEY: "your-client-key",
    TIKTOK_CLIENT_SECRET: "client-secret-123456",
    TIKTOK_REDIRECT_URI: "https://worker.example/oauth/tiktok/callback",
  }), false);
  assert.equal(tiktokOAuthConfigurationIsValid({
    AUTH_SECRET: "x".repeat(40),
    TIKTOK_CLIENT_KEY: "client-key-123",
    TIKTOK_CLIENT_SECRET: "client-secret-123456",
    TIKTOK_REDIRECT_URI: "https://worker.example/not-the-callback",
  }), false);
});

test("TikTok PKCE challenge uses SHA-256 hex encoding required by the Android flow", async () => {
  const verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
  const expected = createHash("sha256").update(verifier).digest("hex");
  assert.equal(await tiktokPkceChallenge(verifier), expected);
  assert.equal(await tiktokPkceChallenge(verifier).then((value) => value.length), 64);
});

const step = (overrides = {}) => ({
  type: "http-request",
  method: "GET",
  url: "https://api.example.com/v1",
  headers: {},
  query: {},
  ...overrides,
});

test("rejects literal Authorization and proxy-authorization headers", () => {
  assert.equal(containsInlineWorkflowCredential([step({
    headers: { Authorization: "Bearer real-token" },
  })]), true);
  assert.equal(containsInlineWorkflowCredential([step({
    headers: { "Proxy-Authorization": "real-token" },
  })]), true);
});

test("accepts exact secret references in sensitive headers", () => {
  assert.equal(containsInlineWorkflowCredential([step({
    headers: { Authorization: "Bearer {{secret:API_TOKEN}}" },
  })]), false);
  assert.equal(containsInlineWorkflowCredential([step({
    headers: { "Proxy-Authorization": "{{secret:PROXY_TOKEN}}" },
  })]), false);
});

test("rejects secret-bearing cleartext HTTP workflows before backend persistence", () => {
  assert.equal(containsInlineWorkflowCredential([step({
    url: "http://api.example.com/v1",
    headers: { Authorization: "Bearer {{secret:API_TOKEN}}" },
  })]), true);
  assert.equal(containsInlineWorkflowCredential([step({
    url: "http://api.example.com/v1",
    headers: { "X-Custom-Value": "{{secret:API_KEY}}" },
  })]), true);
  assert.equal(containsInlineWorkflowCredential([step({
    url: "http://api.example.com/status",
    headers: { Accept: "application/json" },
  })]), false);
  assert.equal(containsInlineWorkflowCredential([{
    type: "open-url",
    url: "http://example.com/?token={{secret:API_TOKEN}}",
  }]), true);
  assert.equal(containsInlineWorkflowCredential([{
    type: "open-url",
    url: "http://example.com/status",
  }]), false);
  assert.equal(containsInlineWorkflowCredential([{
    type: "open-url",
    url: "http://api.telegram.org/bot123456:ABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890/sendMessage",
  }]), true);
});

test("rejects literal sensitive query values but accepts secret references", () => {
  assert.equal(containsInlineWorkflowCredential([step({
    query: { access_token: "real-token" },
  })]), true);
  assert.equal(containsInlineWorkflowCredential([step({
    query: { access_token: "{{secret:API_TOKEN}}" },
  })]), false);
  assert.equal(containsInlineWorkflowCredential([step({
    url: "https://api.example.com/v1?api_key=real-token",
  })]), true);
  assert.equal(containsInlineWorkflowCredential([step({
    url: "https://api.example.com/v1?api_key={{secret:API_KEY}}",
  })]), false);
});

test("rejects recognizable inline credentials in request bodies", () => {
  assert.equal(containsInlineWorkflowCredential([step({
    method: "POST",
    body: '{"refresh_token":"real-refresh-token"}',
  })]), true);
  assert.equal(containsInlineWorkflowCredential([step({
    method: "POST",
    body: '{"refresh_token":"{{secret:REFRESH_TOKEN}}"}',
  })]), false);
});

test("walks nested workflow branches and rejects malformed sensitive query values", () => {
  assert.equal(containsInlineWorkflowCredential([{
    type: "condition",
    onTrue: [step({ headers: { "X-API-Key": "literal-key" } })],
    onFalse: [],
  }]), true);
  assert.equal(containsInlineWorkflowCredential([step({
    query: { token: { unexpected: "shape" } },
  })]), true);
});

test("the actual Worker workflow validator rejects inline credentials before persistence", () => {
  const unsafe = validateScript({
    id: "scenario-1",
    name: "unsafe",
    version: 1,
    steps: [step({ headers: { Authorization: "Bearer literal-token" } })],
  });
  assert.equal(unsafe, null);

  const safe = validateScript({
    id: "scenario-2",
    name: "safe",
    version: 1,
    steps: [step({ headers: { Authorization: "Bearer {{secret:API_TOKEN}}" } })],
  });
  assert.ok(safe);
  assert.equal(safe.id, "scenario-2");
});

test("rejects direct secret placeholders in social post text before sync", () => {
  assert.equal(containsInlineWorkflowCredential([{
    type: "x-publish-text",
    text: "token: {{secret:API_KEY}}",
  }]), true);
  assert.equal(validateScript({
    id: "x-secret-post", name: "Unsafe social post", version: 1,
    steps: [{ type: "x-publish-text", text: "{{secret:API_KEY}}" }],
  }), null);
  assert.ok(validateScript({
    id: "x-safe-post", name: "Safe social post", version: 1,
    steps: [{ type: "x-publish-text", text: "Hello from workflow" }],
  }));
});

test("workflow validation rejects missing steps, unsafe identity and invalid versions", () => {
  const base = { id: "sync-test-1", name: "Valid draft", version: 1, steps: [] };
  assert.ok(validateScript(base));
  assert.equal(validateScript({ ...base, id: "../bad" }), null);
  assert.equal(validateScript({ ...base, version: 0 }), null);
  assert.equal(validateScript({ ...base, version: 1.5 }), null);
  assert.equal(validateScript({ ...base, version: Number.MAX_SAFE_INTEGER }), null);
  assert.equal(validateScript({ id: base.id, name: base.name, version: 1 }), null);
  assert.equal(validateScript({ ...base, name: "  " }), null);
});

test("workflow canonical JSON sorts keys for stable conflict detection", () => {
  const first = validateScript({
    id: "canonical-1", name: "Stable", version: 1, steps: [],
    metadata: { z: 2, a: 1 },
  });
  const second = validateScript({
    metadata: { a: 1, z: 2 }, steps: [], version: 1, name: "Stable", id: "canonical-1",
  });
  assert.ok(first);
  assert.ok(second);
  assert.equal(first.json, second.json);
});

test("does not scan unrelated non-HTTP data as credentials", () => {
  assert.equal(containsInlineWorkflowCredential([{
    type: "set-variable",
    key: "token",
    value: { type: "str", value: "local workflow variable" },
  }]), false);
});


const healthyEnv = (tableNames, authSecret = "Q8!mZ4#rV2@pL9$xT6^wN3&bK7*eH5?s") => ({
  AUTH_SECRET: authSecret,
  DB: {
    prepare(sql) {
      const runAll = async (args = []) => {
        if (/SELECT aad_version FROM user_vaults LIMIT 0/.test(sql)) {
          if (tableNames.includes("user_vaults_aad_version_missing")) throw new Error("missing aad_version column");
          return { success: true, results: [] };
        }
        assert.match(sql, /sqlite_master/);
        assert.equal(args.length, 8);
        return { results: tableNames.filter((name) => !name.startsWith("user_vaults_")).map((name) => ({ name })) };
      };
      return {
        // D1 supports direct .all() for the zero-row vault-column probe.
        all: () => runAll(),
        bind(...args) {
          return { all: () => runAll(args) };
        },
      };
    },
  },
});

test("health endpoint only reports ready after all migrations and auth configuration are valid", async () => {
  const tables = ["users", "scripts", "deleted_scripts", "auth_rate_limits", "user_vaults", "tiktok_oauth_states", "tiktok_oauth_claims", "tiktok_user_tokens"];
  const ready = await worker.fetch(new Request("https://worker.example/health"), healthyEnv(tables));
  assert.equal(ready.status, 200);
  assert.equal((await ready.json()).success, true);

  const missingVaultMigration = await worker.fetch(
    new Request("https://worker.example/health"),
    healthyEnv(tables.filter((name) => name !== "user_vaults")),
  );
  assert.equal(missingVaultMigration.status, 503);
  assert.deepEqual(await missingVaultMigration.json(), {
    success: false,
    error: "Backend is not configured correctly.",
  });

  const missingTikTokBindingMigration = await worker.fetch(
    new Request("https://worker.example/health"),
    healthyEnv(tables.filter((name) => name !== "tiktok_user_tokens")),
  );
  assert.equal(missingTikTokBindingMigration.status, 503);

  const missingVaultAadColumn = await worker.fetch(
    new Request("https://worker.example/health"),
    healthyEnv([...tables, "user_vaults_aad_version_missing"]),
  );
  assert.equal(missingVaultAadColumn.status, 503);

  const badSecret = await worker.fetch(
    new Request("https://worker.example/health"),
    healthyEnv(tables, "A".repeat(64)),
  );
  assert.equal(badSecret.status, 503);
});


test("stale single-workflow saves are rejected instead of silently succeeding", () => {
  assert.equal(isStaleWorkflowWrite(1, 2), true);
  assert.equal(isStaleWorkflowWrite(2, 2), false);
  assert.equal(isStaleWorkflowWrite(3, 2), false);
  assert.equal(isStaleWorkflowWrite(1, null), false);
});

test("script listing is owner-scoped and never exposes another account's workflows", async () => {
  const fixture = workflowWriteEnv([
    { userId: "user-a", script: { id: "shared-id", name: "A private workflow", version: 1, steps: [] } },
    { userId: "user-b", script: { id: "shared-id", name: "B private workflow", version: 7, steps: [] } },
  ]);
  const response = await getScriptsAsUser(fixture.env, "user-a");

  assert.equal(response.status, 200);
  const payload = await response.json();
  assert.equal(payload.success, true);
  assert.deepEqual(payload.scripts.map((item) => item.name), ["A private workflow"]);
});

test("single-workflow API rejects stale versions and preserves the newer server copy", async () => {
  const current = { id: "versioned-1", name: "Current", version: 2, steps: [] };
  const fixture = workflowWriteEnv([{ script: current }]);
  const response = await postSingleWorkflow(fixture.env, {
    id: current.id, name: "Stale edit", version: 1, steps: [],
  });

  assert.equal(response.status, 409);
  assert.match((await response.json()).error, /newer workflow version/i);
  const stored = fixture.scripts.get("user-a:versioned-1");
  assert.equal(stored.version, 2);
  assert.equal(JSON.parse(stored.script_json).name, "Current");
});

test("single-workflow API accepts a strictly newer version", async () => {
  const current = { id: "versioned-2", name: "Old", version: 1, steps: [] };
  const fixture = workflowWriteEnv([{ script: current }]);
  const response = await postSingleWorkflow(fixture.env, {
    id: current.id, name: "Updated", version: 2, steps: [],
  });

  assert.equal(response.status, 200);
  assert.equal((await response.json()).success, true);
  const stored = fixture.scripts.get("user-a:versioned-2");
  assert.equal(stored.version, 2);
  assert.equal(JSON.parse(stored.script_json).name, "Updated");
});

test("single-workflow API detects a concurrent newer save after preflight", async () => {
  const current = { id: "race-versioned", name: "Initial", version: 1, steps: [] };
  const concurrent = validateScript({
    id: current.id, name: "Concurrent newer copy", version: 3, steps: [],
  });
  assert.ok(concurrent);
  let injected = false;
  const fixture = workflowWriteEnv([{ script: current }], {
    beforeScriptInsert({ scripts }) {
      if (injected) return;
      injected = true;
      scripts.set("user-a:race-versioned", {
        user_id: "user-a",
        script_id: "race-versioned",
        name: concurrent.name,
        version: concurrent.version,
        script_json: concurrent.json,
        updated_at: "concurrent",
      });
    },
  });
  const response = await postSingleWorkflow(fixture.env, {
    id: current.id, name: "Stale concurrent edit", version: 2, steps: [],
  });

  assert.equal(response.status, 409);
  assert.match((await response.json()).error, /concurrent save/i);
  const stored = fixture.scripts.get("user-a:race-versioned");
  assert.equal(stored.version, 3);
  assert.equal(stored.name, "Concurrent newer copy");
});

test("single-workflow API rejects equal-version divergent edits", async () => {
  const current = { id: "versioned-3", name: "Server copy", version: 2, steps: [] };
  const fixture = workflowWriteEnv([{ script: current }]);
  const response = await postSingleWorkflow(fixture.env, {
    id: current.id, name: "Other device copy", version: 2, steps: [],
  });

  assert.equal(response.status, 409);
  assert.equal(fixture.scripts.get("user-a:versioned-3").name, "Server copy");
});

test("sync rejects duplicate live workflow identities before mutation", () => {
  assert.equal(hasUniqueSyncIdentities([{ id: "same" }, { id: "same" }], []), false);
});

test("sync rejects duplicate deletion identities before mutation", () => {
  assert.equal(hasUniqueSyncIdentities([], [{ id: "gone" }, { id: "gone" }]), false);
});

test("sync rejects a workflow listed as both live and deleted", () => {
  assert.equal(hasUniqueSyncIdentities([{ id: "same" }], [{ id: "same" }]), false);
});

test("sync accepts distinct live and deleted workflow identities", () => {
  assert.equal(hasUniqueSyncIdentities([{ id: "live-1" }, { id: "live-2" }], [{ id: "gone-1" }]), true);
});


test("stale remote deletion cannot delete a newer live workflow", () => {
  assert.equal(shouldApplyRemoteDeletion(2, 3, null), false);
});

test("stale remote deletion cannot replace a newer deletion tombstone", () => {
  assert.equal(shouldApplyRemoteDeletion(2, null, 3), false);
});

test("deletion at the current version remains applicable", () => {
  assert.equal(shouldApplyRemoteDeletion(3, 3, 2), true);
});

test("newer deletion can remove an older live workflow and tombstone", () => {
  assert.equal(shouldApplyRemoteDeletion(4, 3, 2), true);
});


test("GET /api/v1/scripts skips corrupt persisted rows and remains owner-scoped", async () => {
  const fixture = workflowWriteEnv([{
    script: { id: "healthy-script", name: "Healthy", version: 1, steps: [] },
  }]);
  fixture.scripts.set("user-a:corrupt-row", {
    user_id: "user-a",
    script_id: "corrupt-row",
    name: "Corrupt legacy row",
    version: 1,
    script_json: "{not-json",
    updated_at: "fixture",
  });
  fixture.scripts.set("user-b:private-script", {
    user_id: "user-b",
    script_id: "private-script",
    name: "Private",
    version: 1,
    script_json: JSON.stringify({ id: "private-script", name: "Private", version: 1, steps: [] }),
    updated_at: "fixture",
  });

  const response = await getScriptsAsUser(fixture.env, "user-a");
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.deepEqual(body.scripts.map((script) => script.id), ["healthy-script"]);
});
