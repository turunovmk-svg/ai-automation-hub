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
 */
export function executeTestWorkflowLogic(
  payload: TestWorkflowPayload,
  instanceId: string
): WorkflowExecutionResult {
  const results: StepResult[] = []

  // Step 1: Validate input
  const step1 = executeStep('validate-input', () => {
    if (!payload.input || payload.input.trim().length === 0) {
      throw new Error('Input parameter is required and must not be empty')
    }
    return {
      step: 'validate-input',
      input: payload.input,
      validated: true,
      timestamp: new Date().toISOString(),
    }
  })
  results.push(step1)

  // Step 2: Process data
  const step2 = executeStep('process-data', () => {
    return {
      step: 'process-data',
      inputLength: payload.input.length,
      uppercase: payload.input.toUpperCase(),
      reversed: payload.input.split('').reverse().join(''),
      timestamp: new Date().toISOString(),
    }
  })
  results.push(step2)

  // Step 3: Unstable operation with simulated retries
  const shouldFailFirst =
    typeof payload.input === 'string' && payload.input.includes('--fail-first')
  const step3 = executeStep(
    'unstable-operation',
    () => {
      if (shouldFailFirst) {
        throw new Error(
          'Simulated transient error: service temporarily unavailable'
        )
      }
      return {
        step: 'unstable-operation',
        status: 'completed',
        result: 'operation succeeded',
        timestamp: new Date().toISOString(),
      }
    },
    { retries: 3 }
  )
  results.push(step3)

  // Step 4: Finalize
  const step4 = executeStep('finalize', () => {
    return {
      step: 'finalize',
      totalSteps: results.length,
      allCompleted: true,
      finalOutput: `Processed: ${payload.input}`,
      timestamp: new Date().toISOString(),
    }
  })
  results.push(step4)

  return {
    status: 'completed',
    results,
  }
}

/**
 * Execute a single step with error handling.
 */
function executeStep(
  stepName: string,
  handler: () => unknown,
  _options?: { retries?: number }
): StepResult {
  try {
    const output = handler()
    return {
      stepName,
      status: 'completed',
      output,
      timestamp: new Date().toISOString(),
    }
  } catch (error: any) {
    return {
      stepName,
      status: 'failed',
      error: error?.message ?? String(error),
      timestamp: new Date().toISOString(),
    }
  }
}
