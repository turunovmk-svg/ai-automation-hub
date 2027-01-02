export interface TestWorkflowPayload {
  input: string
  idempotencyKey?: string
  triggerSource: string
}

export interface StepResult {
  stepName: string
  status: 'completed' | 'failed'
  output?: unknown
  error?: string
  timestamp: string
}

export interface WorkflowExecutionResult {
  status: 'completed' | 'failed'
  results: StepResult[]
}

/**
 * Pure business logic for the test workflow.
 * No Cloudflare-specific imports - testable in any JavaScript/TypeScript environment.
 *
 * This is a local deterministic workflow fixture, not a production dispatch path.
 * Failed steps must never be reported as a successful workflow.
 */
export function executeTestWorkflowLogic(
  payload: TestWorkflowPayload,
  _instanceId: string
): WorkflowExecutionResult {
  const results: StepResult[] = []

  const validation = executeStep('validate-input', () => {
    if (typeof payload.input !== 'string' || payload.input.trim().length === 0) {
      throw new Error('Input parameter is required and must not be empty')
    }
    return {
      step: 'validate-input',
      input: payload.input,
      validated: true,
      timestamp: new Date().toISOString(),
    }
  })
  results.push(validation)
  if (validation.status === 'failed') {
    return { status: 'failed', results }
  }

  const processed = executeStep('process-data', () => ({
    step: 'process-data',
    inputLength: payload.input.length,
    uppercase: payload.input.toUpperCase(),
    reversed: payload.input.split('').reverse().join(''),
    timestamp: new Date().toISOString(),
  }))
  results.push(processed)
  if (processed.status === 'failed') {
    return { status: 'failed', results }
  }

  // Exercise bounded retry semantics: --fail-first fails once and then recovers;
  // --always-fail stays broken so failure propagation can be tested without I/O.
  const unstable = executeRetryableStep('unstable-operation', (attempt) => {
    if (payload.input.includes('--always-fail') ||
        (payload.input.includes('--fail-first') && attempt === 1)) {
      throw new Error('Simulated transient error: service temporarily unavailable')
    }
    return {
      step: 'unstable-operation',
      status: 'completed',
      attempts: attempt,
      result: 'operation succeeded',
      timestamp: new Date().toISOString(),
    }
  }, 3)
  results.push(unstable)
  if (unstable.status === 'failed') {
    return { status: 'failed', results }
  }

  const finalized = executeStep('finalize', () => ({
    step: 'finalize',
    totalSteps: results.length + 1,
    allCompleted: results.every((result) => result.status === 'completed'),
    finalOutput: `Processed: ${payload.input}`,
    timestamp: new Date().toISOString(),
  }))
  results.push(finalized)

  return {
    status: results.every((result) => result.status === 'completed') ? 'completed' : 'failed',
    results,
  }
}

function executeRetryableStep(
  stepName: string,
  handler: (attempt: number) => unknown,
  retries: number
): StepResult {
  let lastError: unknown
  for (let attempt = 1; attempt <= retries + 1; attempt += 1) {
    try {
      return {
        stepName,
        status: 'completed',
        output: handler(attempt),
        timestamp: new Date().toISOString(),
      }
    } catch (error) {
      lastError = error
    }
  }
  return {
    stepName,
    status: 'failed',
    error: lastError instanceof Error ? lastError.message : String(lastError),
    timestamp: new Date().toISOString(),
  }
}

function executeStep(stepName: string, handler: () => unknown): StepResult {
  try {
    return {
      stepName,
      status: 'completed',
      output: handler(),
      timestamp: new Date().toISOString(),
    }
  } catch (error) {
    return {
      stepName,
      status: 'failed',
      error: error instanceof Error ? error.message : String(error),
      timestamp: new Date().toISOString(),
    }
  }
}
