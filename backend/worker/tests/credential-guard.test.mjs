import test from "node:test";
import assert from "node:assert/strict";
import { containsInlineWorkflowCredential, validateScript } from "../src/index.ts";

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

test("does not scan unrelated non-HTTP data as credentials", () => {
  assert.equal(containsInlineWorkflowCredential([{
    type: "set-variable",
    key: "token",
    value: { type: "str", value: "local workflow variable" },
  }]), false);
});
