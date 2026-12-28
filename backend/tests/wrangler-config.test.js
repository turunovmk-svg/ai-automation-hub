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
    assert.equal(setting(workflowConfig, 'name'), 'ai-automation-hub-workflow-api-prototype')
    assert.equal(setting(workflowConfig, 'main'), 'src/index.ts')
    assert.notEqual(setting(accountConfig, 'name'), setting(workflowConfig, 'name'))
  })
})
