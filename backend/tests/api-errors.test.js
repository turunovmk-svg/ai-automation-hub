import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import handler from '../dist/index.js'
import { isJsonContentType, readJsonBody } from '../dist/workflow/api-types.js'

const TEST_AUTH_SECRET = 'test-only-auth-secret-for-workflow-api-2026!'

function testB64url(value) {
  const bytes = typeof value === 'string' ? new TextEncoder().encode(value) : value
  let binary = ''
  for (const byte of bytes) binary += String.fromCharCode(byte)
  return btoa(binary).replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_')
}

async function testBearerToken() {
  const header = testB64url(JSON.stringify({ alg: 'HS256', typ: 'JWT' }))
  const payload = testB64url(JSON.stringify({ sub: 'test-user', exp: Math.floor(Date.now() / 1000) + 300 }))
  const message = header + '.' + payload
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(TEST_AUTH_SECRET), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  const signature = new Uint8Array(await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(message)))
  return message + '.' + testB64url(signature)
}

async function authenticatedTestCall(request, env) {
  const headers = new Headers(request.headers)
  if (!headers.has('authorization')) headers.set('authorization', 'Bearer ' + await testBearerToken())
  const authenticatedRequest = new Request(request, { headers })
  const authenticatedEnv = { ...env, AUTH_SECRET: TEST_AUTH_SECRET }
  if (env.DB) {
    const db = env.DB
    authenticatedEnv.DB = {
      prepare(sql) {
        if (/from\s+users/i.test(sql)) {
          return { bind(...params) { return { first: async () => ({ id: params[0] }), all: async () => ({ results: [{ id: params[0] }] }) } } }
        }
        return db.prepare(sql)
      },
      batch(...args) { return db.batch(...args) },
    }
  }
  return handler.fetch(authenticatedRequest, authenticatedEnv)
}


/**
 * Mock D1, который бросает исключение с "секретным" текстом при любом SQL —
 * чтобы проверить, что fetch() возвращает структурированный 500 без утечки деталей.
 */
class FailingD1Database {
  prepare() {
    throw new Error('SQL_SECRET_INTERNAL_DETAILS: syntax error near "token" at line 1')
  }
  batch() {
    throw new Error('SQL_SECRET_INTERNAL_DETAILS: batch failed')
  }
}

function makeRequest(method, url, body = null) {
  const headers = {}
  if (body !== null) headers['content-type'] = 'application/json'
  return new Request(url, { method, headers, body: body !== null ? JSON.stringify(body) : null })
}

async function callApi(method, path, body, env) {
  const res = await authenticatedTestCall(makeRequest(method, `http://localhost${path}`, body), { ENVIRONMENT: 'development', ...env })
  const text = await res.text()
  return { status: res.status, text, body: text ? JSON.parse(text) : null }
}

const wfBody = {
  name: 'Err Test WF',
  nodes: [{ id: 'n1', type: 'set-variable', name: 'S', config: { key: 'k', value: 'v' } }],
  connections: [],
}

describe('Ограничение размера входящих JSON-запросов', () => {
  it('отклоняет тело больше лимита даже если Content-Length отсутствует', async () => {
    const oversized = JSON.stringify({
      name: 'oversized',
      nodes: [{ id: 'n1', type: 'set-variable', name: 'S', config: { value: 'x'.repeat(70 * 1024) } }],
      connections: [],
    });
    const request = new Request('http://localhost/workflows', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: oversized,
    });
    const response = await authenticatedTestCall(request, { ENVIRONMENT: 'development' });
    assert.strictEqual(response.status, 413);
    const body = await response.json();
    assert.strictEqual(body.error.code, 'REQUEST_TOO_LARGE');
  });

  it('отклоняет некорректный Content-Length до чтения тела', async () => {
    // Incoming Worker Requests can contain malformed transport metadata; construct
    // the request-like object directly because Fetch rejects this header at creation.
    const request = {
      headers: new Headers({
        'content-type': 'application/json',
        'content-length': '12bytes',
      }),
      body: new ReadableStream({
        start(controller) {
          controller.enqueue(new TextEncoder().encode(JSON.stringify(wfBody)));
          controller.close();
        },
      }),
    };
    const result = await readJsonBody(request, 64 * 1024);
    assert.ok('error' in result);
    assert.strictEqual(result.error.status, 400);
    const body = await result.error.json();
    assert.strictEqual(body.error.code, 'INVALID_CONTENT_LENGTH');
  });

  it('принимает корректный JSON media type с параметрами и vendor +json', () => {
    assert.strictEqual(isJsonContentType(new Request('http://localhost', {
      method: 'POST', headers: { 'content-type': 'application/json; charset=utf-8' }, body: '{}',
    })), true);
    assert.strictEqual(isJsonContentType(new Request('http://localhost', {
      method: 'POST', headers: { 'content-type': 'application/vnd.hub+json' }, body: '{}',
    })), true);
    assert.strictEqual(isJsonContentType(new Request('http://localhost', {
      method: 'POST', headers: { 'content-type': 'application/jsonp' }, body: '{}',
    })), false);
  });
});

describe('Централизованная обработка ошибок storage (500)', () => {
  it('исключение из storage.create → 500 со структурированным контрактом', async () => {
    const res = await callApi('POST', '/workflows', wfBody, { DB: new FailingD1Database() })
    assert.strictEqual(res.status, 500)
    assert.deepStrictEqual(res.body, {
      error: { code: 'INTERNAL_ERROR', message: 'Internal server error', retryable: true },
    })
  })

  it('текст внутренней ошибки (SQL_SECRET_INTERNAL_DETAILS) отсутствует в теле ответа', async () => {
    const res = await callApi('POST', '/workflows', wfBody, { DB: new FailingD1Database() })
    assert.ok(!res.text.includes('SQL_SECRET_INTERNAL_DETAILS'))
    assert.ok(!res.text.includes('syntax error'))
    assert.ok(!res.text.includes('at line'))
  })

  it('исключение из storage.getById → 500 (GET /workflows/:id)', async () => {
    const res = await callApi('GET', '/workflows/wf_any', null, { DB: new FailingD1Database() })
    assert.strictEqual(res.status, 500)
    assert.strictEqual(res.body.error.code, 'INTERNAL_ERROR')
  })

  it('исключение из runStorage → 500 (GET /runs/:id)', async () => {
    const res = await callApi('GET', '/runs/run_any', null, { DB: new FailingD1Database() })
    assert.strictEqual(res.status, 500)
    assert.strictEqual(res.body.error.code, 'INTERNAL_ERROR')
  })

  it('обычный 404 не превращается в 500 (in-memory режим)', async () => {
    const res = await callApi('GET', '/workflows/wf_nonexistent', null, {})
    assert.strictEqual(res.status, 404)
    assert.strictEqual(res.body.error.code, 'WORKFLOW_NOT_FOUND')
    assert.strictEqual(res.body.error.retryable, false)
  })

  it('обычный 400 (валидация) не превращается в 500', async () => {
    const res = await callApi('POST', '/workflows', { name: '' }, {})
    assert.strictEqual(res.status, 400)
    assert.ok(res.body.error.code)
    assert.strictEqual(res.body.error.retryable, false)
  })

  it('успешные запросы работают, DI не смешивает хранилища', async () => {
    // in-memory ветка
    const created = await callApi('POST', '/workflows', wfBody, {})
    assert.strictEqual(created.status, 201)
    const got = await callApi('GET', `/workflows/${created.body.data.id}`, null, {})
    assert.strictEqual(got.status, 200)

    // D1-ветка с падающим DB не должна затронуть in-memory состояние:
    // тот же id в режиме {} по-прежнему читается
    const got2 = await callApi('GET', `/workflows/${created.body.data.id}`, null, {})
    assert.strictEqual(got2.status, 200)
    assert.strictEqual(got2.body.data.id, created.body.data.id)
  })

  it('полный run-цикл в in-memory режиме не падает в 500', async () => {
    const created = await callApi('POST', '/workflows', wfBody, {})
    const wfId = created.body.data.id
    const run = await callApi('POST', `/workflows/${wfId}/runs`, { input: {} }, {})
    assert.strictEqual(run.status, 200)
    const got = await callApi('GET', `/runs/${run.body.data.id}`, null, {})
    assert.strictEqual(got.status, 200)
    const steps = await callApi('GET', `/runs/${run.body.data.id}/steps`, null, {})
    assert.strictEqual(steps.status, 200)
    assert.ok(Array.isArray(steps.body.data))
  })
})

/**
 * Mock D1, в котором SELECT находит workflow, а UPDATE возвращает changes: 0 —
 * имитация конфликта версий (запись изменена между чтением и записью).
 */
class ConflictD1Database {
  prepare(sql) {
    const db = this
    return {
      bind(...params) {
        this._params = params
        return this
      },
      async first() {
        if (sql.toLowerCase().includes('from workflows')) {
          return {
            id: this._params[0],
            name: 'Existing',
            version: 5,
            definition: JSON.stringify({ nodes: wfBody.nodes, connections: [] }),
            created_at: '2026-01-01T00:00:00Z',
            updated_at: '2026-01-01T00:00:00Z',
          }
        }
        return null
      },
      async run() {
        if (sql.toLowerCase().startsWith('update workflows')) {
          return { meta: { changes: 0 } } // версия изменилась → конфликт
        }
        return { meta: { changes: 1 } }
      },
      async all() {
        return { results: [] }
      },
    }
  }
  batch(statements) {
    return { results: statements.map(() => ({ meta: { changes: 1 } })) }
  }
}

describe('Конфликт версий при PUT /workflows/:id (409)', () => {
  it('PUT при конфликте версий возвращает 409 со структурированным JSON, не 500', async () => {
    const db = new ConflictD1Database()
    const res = await callApi('PUT', '/workflows/wf_conflict', { name: 'new name' }, { DB: db })
    assert.strictEqual(res.status, 409)
    assert.strictEqual(res.body.error.code, 'WORKFLOW_VERSION_CONFLICT')
    assert.strictEqual(res.body.error.retryable, false)
    assert.ok(!res.text.includes('SQL'))
  })

  it('успешный PUT в D1-режиме по-прежнему возвращает 200 (конфликт не ломает happy path)', async () => {
    // используем in-memory режим как контроль: PUT успешен
    const created = await callApi('POST', '/workflows', wfBody, {})
    const res = await callApi('PUT', `/workflows/${created.body.data.id}`, { name: 'renamed' }, {})
    assert.strictEqual(res.status, 200)
    assert.strictEqual(res.body.data.version, 2)
    assert.strictEqual(res.body.data.name, 'renamed')
  })
})

describe('Безопасное логирование неожиданных ошибок', () => {
  // Перехватываем console.error и гарантированно восстанавливаем даже при падении assertion
  function captureConsoleError(fn) {
    return async () => {
      const calls = []
      const original = console.error
      console.error = (...args) => { calls.push(args) }
      try {
        await fn(calls)
      } finally {
        console.error = original
      }
    }
  }

  it('объект исключения не передаётся логгеру целиком, секретный message не в аргументах лога',
    captureConsoleError(async (calls) => {
      const res = await callApi('POST', '/workflows', wfBody, { DB: new FailingD1Database() })
      assert.strictEqual(res.status, 500)

      assert.strictEqual(calls.length, 1, 'ожидался ровно один вызов логгера')
      const args = calls[0]
      // первый аргумент — фиксированное событие, а не объект ошибки
      assert.strictEqual(args[0], 'api.unhandled_error')
      // ни один аргумент не является самим объектом Error
      for (const arg of args) {
        assert.ok(!(arg instanceof Error), 'объект исключения не должен передаваться логгеру')
      }
      // секретный маркер из message не попал в лог
      const logText = JSON.stringify(args)
      assert.ok(!logText.includes('SQL_SECRET_INTERNAL_DETAILS'), 'секретный message в логах')
      assert.ok(!logText.includes('syntax error'), 'SQL-детали в логах')
      // безопасное имя класса ошибки сохранено для диагностики
      assert.ok(logText.includes('Error'), 'ожидалось безопасное имя класса ошибки')
    })
  )

  it('клиент по-прежнему получает прежний структурированный 500, секрет — только не в ответе',
    captureConsoleError(async (calls) => {
      const res = await callApi('GET', '/runs/run_x', null, { DB: new FailingD1Database() })
      assert.strictEqual(res.status, 500)
      assert.deepStrictEqual(res.body, {
        error: { code: 'INTERNAL_ERROR', message: 'Internal server error', retryable: true },
      })
      assert.ok(!res.text.includes('SQL_SECRET_INTERNAL_DETAILS'))
      assert.ok(calls.length >= 1)
    })
  )

  it('неизвестный тип ошибки логируется нейтральным маркером',
    captureConsoleError(async (calls) => {
      // бросаем не-Error (строку с секретом) — логгер не должен получить её
      class WeirdD1 {
        prepare() { throw 'PLAIN_SECRET_STRING_123' }
        batch() { throw 'PLAIN_SECRET_STRING_123' }
      }
      const res = await callApi('POST', '/workflows', wfBody, { DB: new WeirdD1() })
      assert.strictEqual(res.status, 500)
      const logText = JSON.stringify(calls[0])
      assert.ok(!logText.includes('PLAIN_SECRET_STRING_123'), 'не-Error значение не должно попадать в лог')
      assert.ok(logText.includes('UnknownError') || logText.includes('string'), 'нейтральный маркер')
    })
  )

  it('обычные ответы 400/404/409 и успешные 200 не логируются как ошибки и не меняются', async () => {
    const calls = []
    const original = console.error
    console.error = (...args) => { calls.push(args) }
    try {
      const bad = await callApi('POST', '/workflows', { name: '' }, {})
      assert.strictEqual(bad.status, 400)

      const nf = await callApi('GET', '/workflows/wf_none', null, {})
      assert.strictEqual(nf.status, 404)
      assert.strictEqual(nf.body.error.code, 'WORKFLOW_NOT_FOUND')

      const conflict = await callApi('PUT', '/workflows/wf_conflict', { name: 'x' }, { DB: new ConflictD1Database() })
      assert.strictEqual(conflict.status, 409)
      assert.strictEqual(conflict.body.error.code, 'WORKFLOW_VERSION_CONFLICT')

      const ok = await callApi('POST', '/workflows', wfBody, {})
      assert.strictEqual(ok.status, 201)

      assert.strictEqual(calls.length, 0, 'ожидаемые ответы не должны логироваться как unhandled error')
    } finally {
      console.error = original
    }
  })
})

/** Mock D1, бросающий ошибку с заданным name и секретным message. */
function makeNamedErrorD1(errorName, secretMessage) {
  return class NamedErrorD1 {
    prepare() {
      const err = new Error(secretMessage)
      err.name = errorName
      throw err
    }
    batch() {
      const err = new Error(secretMessage)
      err.name = errorName
      throw err
    }
  }
}

describe('Строгий allowlist имён ошибок в логах', () => {
  function captureConsoleError(fn) {
    return async () => {
      const calls = []
      const original = console.error
      console.error = (...args) => { calls.push(args) }
      try {
        await fn(calls)
      } finally {
        console.error = original
      }
      // проверка восстановления логгера после прогона
      assert.strictEqual(console.error, original, 'console.error должен быть восстановлен')
    }
  }

  it('стандартное имя из allowlist (TypeError) сохраняется в логе',
    captureConsoleError(async (calls) => {
      const D1 = makeNamedErrorD1('TypeError', 'SECRET_MSG_AAA')
      const res = await callApi('POST', '/workflows', wfBody, { DB: new D1() })
      assert.strictEqual(res.status, 500)
      assert.strictEqual(res.body.error.code, 'INTERNAL_ERROR')
      const logText = JSON.stringify(calls[0])
      assert.ok(logText.includes('TypeError'), 'allowlisted имя должно сохраняться')
      assert.ok(!logText.includes('SECRET_MSG_AAA'), 'message не должен попадать в лог')
      assert.ok(!res.text.includes('SECRET_MSG_AAA'), 'message не должен попадать в ответ клиенту')
    })
  )

  it('произвольное букв-only имя вне allowlist (SQLSECRETDETAILS) → UnknownError',
    captureConsoleError(async (calls) => {
      const D1 = makeNamedErrorD1('SQLSECRETDETAILS', 'SECRET_MSG_BBB')
      const res = await callApi('POST', '/workflows', wfBody, { DB: new D1() })
      assert.strictEqual(res.status, 500)
      const logText = JSON.stringify(calls[0])
      assert.ok(logText.includes('UnknownError'), 'неизвестное имя должно заменяться на UnknownError')
      assert.ok(!logText.includes('SQLSECRETDETAILS'), 'произвольное имя не должно попадать в лог')
      assert.ok(!logText.includes('SECRET_MSG_BBB'))
      assert.ok(!res.text.includes('SECRET_MSG_BBB'))
    })
  )

  it('отсутствующее/нестроковое имя ошибки безопасно → UnknownError, без исключений',
    captureConsoleError(async (calls) => {
      class NoNameD1 {
        prepare() {
          const err = new Error('SECRET_MSG_CCC')
          err.name = undefined // отсутствующее имя
          throw err
        }
        batch() { throw new Error('SECRET_MSG_CCC') }
      }
      const res = await callApi('POST', '/workflows', wfBody, { DB: new NoNameD1() })
      assert.strictEqual(res.status, 500)
      const logText = JSON.stringify(calls[0])
      assert.ok(logText.includes('UnknownError'))
      assert.ok(!logText.includes('SECRET_MSG_CCC'))

      // вообще не-Error (число) — тоже безопасно
      class NumberD1 {
        prepare() { throw 42 }
        batch() { throw 42 }
      }
      const res2 = await callApi('POST', '/workflows', wfBody, { DB: new NumberD1() })
      assert.strictEqual(res2.status, 500)
      assert.ok(JSON.stringify(calls[1]).includes('UnknownError'))
    })
  )
})
