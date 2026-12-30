import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { readFileSync } from 'node:fs'

const accountConfig = readFileSync(new URL('../worker/wrangler.toml', import.meta.url), 'utf8')
const workflowConfig = readFileSync(new URL('../wrangler.toml', import.meta.url), 'utf8')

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
})
