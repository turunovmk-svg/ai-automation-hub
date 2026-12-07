export const EVAL_TIMEOUT_MS = 10_000;

export function normalizeMaxSessions(value) {
  const requested = Number(value || 8);
  return Number.isSafeInteger(requested) && requested > 0
    ? Math.min(requested, 32)
    : 8;
}

export async function withTimeout(operation, timeoutMs, onTimeout = async () => {}, message = "Operation timed out") {
  let timer;
  let timedOut = false;
  const timeout = new Promise((_, reject) => {
    timer = setTimeout(() => {
      timedOut = true;
      reject(new Error(message));
    }, timeoutMs);
  });
  try {
    return await Promise.race([Promise.resolve(operation), timeout]);
  } catch (error) {
    if (timedOut) {
      try { await onTimeout(); } catch { /* Preserve the timeout error. */ }
    }
    throw error;
  } finally {
    clearTimeout(timer);
  }
}
