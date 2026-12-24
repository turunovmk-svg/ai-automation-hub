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
