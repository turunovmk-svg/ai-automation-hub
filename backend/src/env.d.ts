import type {
  D1Database,
  Queue,
  Workflow,
} from '@cloudflare/workers-types'

interface __BaseEnv_Env {
  DB: D1Database
  /** Identity database owned by the account API; distinct from workflow storage in staging. */
  AUTH_DB?: D1Database
  WORKFLOW_QUEUE?: Queue<import('./workflow/types').WorkflowQueueMessage>
  AUTH_SECRET?: string
  /** Staging-only secret used to verify retry and DLQ behavior. */
  E2E_QUEUE_FAILURE_TOKEN?: string
  ENVIRONMENT: 'development' | 'staging' | 'production'
  LOG_LEVEL: 'info'
  TEST_WORKFLOW: Workflow<
    Parameters<import('./src/index').TestWorkflow['run']>[0]['payload']
  >
}

declare namespace Cloudflare {
  interface GlobalProps {
    mainModule: typeof import('./src/index')
  }
  interface Env extends __BaseEnv_Env {}
}

interface Env extends __BaseEnv_Env {}

type StringifyValues<EnvType extends Record<string, unknown>> = {
  [Binding in keyof EnvType]: EnvType[Binding] extends string
    ? EnvType[Binding]
    : string
}

declare namespace NodeJS {
  interface ProcessEnv extends StringifyValues<
    Pick<Cloudflare.Env, 'ENVIRONMENT' | 'LOG_LEVEL'>
  > {}
}
