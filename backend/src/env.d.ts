import type {
  D1Database,
  Workflow,
} from '@cloudflare/workers-types'

interface __BaseEnv_Env {
  DB: D1Database
  API_TOKEN?: string // wrangler secret (не в [vars])
  BROWSER_RUNNER_URL?: string
  BROWSER_RUNNER_TOKEN?: string
  ENVIRONMENT: 'development'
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
