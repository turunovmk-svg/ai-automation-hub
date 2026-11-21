import {
  WorkflowEntrypoint,
  WorkflowEvent,
  WorkflowStep,
} from 'cloudflare:workers'

import {
  executeTestWorkflowLogic,
  type TestWorkflowPayload,
  type WorkflowExecutionResult,
} from './testWorkflowLogic.js'

export interface TestWorkflowEnv {
  DB: unknown
}

export class TestWorkflow extends WorkflowEntrypoint<
  TestWorkflowEnv,
  TestWorkflowPayload
> {
  async run(
    event: WorkflowEvent<TestWorkflowPayload>,
    step: WorkflowStep
  ): Promise<{ status: string; results: unknown[] }> {
    const payload = event.payload

    // Execute pure logic
    const result: WorkflowExecutionResult = executeTestWorkflowLogic(
      payload,
      event.instanceId
    )

    // Map results to WorkflowStep-compatible format
    const mappedResults = result.results.map((r) => ({
      stepName: r.stepName,
      status: r.status,
      output: r.output,
      error: r.error,
      timestamp: r.timestamp,
    }))

    return {
      status: result.status,
      results: mappedResults,
    }
  }
}
