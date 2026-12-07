import test from "node:test";
import assert from "node:assert/strict";
import { EVAL_TIMEOUT_MS, normalizeMaxSessions, withTimeout } from "../limits.mjs";

test("session capacity uses a safe default for invalid values", () => {
  assert.equal(normalizeMaxSessions(undefined), 8);
  assert.equal(normalizeMaxSessions("not-a-number"), 8);
  assert.equal(normalizeMaxSessions("0"), 8);
  assert.equal(normalizeMaxSessions("-1"), 8);
});

test("session capacity is clamped to the supported range", () => {
  assert.equal(normalizeMaxSessions("1"), 1);
  assert.equal(normalizeMaxSessions("8"), 8);
  assert.equal(normalizeMaxSessions("100"), 32);
  assert.equal(EVAL_TIMEOUT_MS, 10_000);
});

test("successful operation completes without invoking timeout cleanup", async () => {
  let cleaned = false;
  const result = await withTimeout(Promise.resolve("ok"), 100, () => { cleaned = true; });
  assert.equal(result, "ok");
  assert.equal(cleaned, false);
});

test("timed out operation invokes cleanup and rejects", async () => {
  let cleaned = false;
  await assert.rejects(
    withTimeout(new Promise(() => {}), 5, () => { cleaned = true; }, "timed out"),
    /timed out/
  );
  assert.equal(cleaned, true);
});
