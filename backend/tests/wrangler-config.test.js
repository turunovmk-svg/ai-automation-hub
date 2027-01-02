import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { readFileSync } from 'node:fs'

const accountConfig = readFileSync(new URL('../worker/wrangler.toml', import.meta.url), 'utf8')
const workflowConfig = readFileSync(new URL('../wrangler.toml', import.meta.url), 'utf8')
const stagingAccountConfig = readFileSync(new URL('../worker/wrangler.staging.toml', import.meta.url), 'utf8')
const stagingWorkflowConfig = readFileSync(new URL('../wrangler.staging.toml', import.meta.url), 'utf8')

function setting(source, key) {
  const match = source.match(new RegExp('^\\s*' + key + '\\s*=\\s*"([^"]*)"', 'm'))
  return match?.[1]
}

describe('Wrangler project separation', () => {
  it('uses distinct explicit Worker names and entrypoints', () => {
    assert.equal(setting(accountConfig, 'name'), 'ai-automation-hub-account-api')
    assert.equal(setting(accountConfig, 'main'), 'src/index.ts')
    assert.equal(setting(workflowConfig, 'name'), 'ai-automation-hub-backend')
    assert.equal(setting(workflowConfig, 'database_name'), 'ai-automation-hub-db')
    assert.equal(setting(workflowConfig, 'database_id'), 'b48a0a36-9a8e-4b91-bba3-d2c09f706a21')
    assert.ok(workflowConfig.includes('binding = "WORKFLOW_QUEUE"'))
    assert.ok(workflowConfig.includes('queue = "workflow-runs"'))
    assert.ok(workflowConfig.includes('max_batch_size = 10'))
    assert.ok(workflowConfig.includes('max_retries = 5'))
    assert.ok(workflowConfig.includes('dead_letter_queue = "workflow-runs-dlq"'))
    assert.ok(workflowConfig.includes('crons = ["* * * * *"]'), 'scheduled outbox recovery must run every minute')
    assert.equal(setting(workflowConfig, 'main'), 'src/index.ts')
    assert.notEqual(setting(accountConfig, 'name'), setting(workflowConfig, 'name'))
  })

  it('keeps staging account, workflow DBs, queues, and worker names isolated from production', () => {
    assert.equal(setting(stagingAccountConfig, 'name'), 'ai-automation-hub-account-staging-api')
    assert.equal(setting(stagingWorkflowConfig, 'name'), 'ai-automation-hub-staging-backend')
    assert.equal(setting(stagingWorkflowConfig, 'database_name'), 'ai-automation-hub-staging')
    assert.equal(setting(stagingWorkflowConfig, 'database_id'), '4dfe68ca-2661-4678-b594-0d82c0f88647')
    assert.ok(stagingWorkflowConfig.includes('binding = "AUTH_DB"'))
    assert.ok(stagingWorkflowConfig.includes('database_id = "e92114bc-783d-4b0e-9dc5-22ce830f19ce"'))
    assert.ok(stagingWorkflowConfig.includes('queue = "ai-automation-hub-staging-runs"'))
    assert.ok(stagingWorkflowConfig.includes('dead_letter_queue = "ai-automation-hub-staging-dlq"'))
    assert.ok(stagingWorkflowConfig.includes('ENVIRONMENT = "staging"'))
    assert.ok(!stagingWorkflowConfig.includes('b48a0a36-9a8e-4b91-bba3-d2c09f706a21'))
    assert.ok(!stagingWorkflowConfig.includes('db45cc20e78744a1a04e5a60e125a7b5'))
    assert.ok(!stagingWorkflowConfig.includes('c149d6676233439fbf95d02b6cf3e941'))
    assert.ok(!stagingAccountConfig.includes('REPLACE_WITH_YOUR_CLOUDFLARE_D1_DATABASE_ID'))
    assert.ok(!stagingAccountConfig.includes('b15c4b73-767f-4a44-bc15-9a492625ae75'))
  })
})
