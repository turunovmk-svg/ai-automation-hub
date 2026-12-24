import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import handler from '../dist/index.js'

/**
 * HTTP-тесты для CRUD API workflow.
 * Проверяют реальные HTTP-обработчики через Request/Response в Node.js.
 * Это не полноценный интеграционный тест Cloudflare (Wrangler недоступен в
 * текущей среде из-за отсутствия workerd бинарника), но покрывает реальную
 * логику обработки запросов.
 */

function makeRequest(method, url, body = null, contentType = 'application/json') {
  const headers = {}
  if (body !== null) {
    headers['content-type'] = contentType
  }
  return new Request(url, {
    method,
    headers,
    body: body !== null ? JSON.stringify(body) : null,
  })
}

async function callHandler(method, url, body = null, contentType = 'application/json') {
  const request = makeRequest(method, url, body, contentType)
  const response = await handler.fetch(request, {})
  return response
}

async function jsonBody(response) {
  return await response.json()
}

describe('Persistent workflow API security gate', () => {
  it('fails closed for persistent workflow/run routes even if a bearer token is supplied', async () => {
    const env = { ENVIRONMENT: 'production', DB: {} };
    const routes = [
      ['GET', 'http://localhost/workflows'],
      ['POST', 'http://localhost/workflows'],
      ['GET', 'http://localhost/workflows/wf_private'],
      ['POST', 'http://localhost/workflows/wf_private/runs'],
      ['GET', 'http://localhost/runs/run_private'],
      ['GET', 'http://localhost/runs/run_private/steps'],
      ['GET', 'http://localhost/workflows/test/run_private'],
    ];

    for (const [method, url] of routes) {
      const request = new Request(url, {
        method,
        headers: { authorization: 'Bearer unverified-token' },
      });
      const response = await handler.fetch(request, env);
      assert.strictEqual(response.status, 503, `${method} ${new URL(url).pathname}`);
      const body = await jsonBody(response);
      assert.strictEqual(body.error.code, 'WORKFLOW_API_AUTH_NOT_CONFIGURED');
      assert.strictEqual(body.error.retryable, false);
    }
  });

  it('fails closed in production even when the D1 binding is missing', async () => {
    const response = await handler.fetch(
      new Request('http://localhost/workflows'),
      { ENVIRONMENT: 'production' },
    );
    assert.strictEqual(response.status, 503);
    const body = await jsonBody(response);
    assert.strictEqual(body.error.code, 'WORKFLOW_API_AUTH_NOT_CONFIGURED');
  });

  it('disables in-memory simulated test-trigger routes in production even when auth is configured', async () => {
    // The gate runs before token parsing, so this test only needs to prove that
    // a configured production deployment cannot claim a simulated trigger succeeded.
    const env = {
      ENVIRONMENT: 'production',
      DB: {},
      AUTH_SECRET: 'test-only-secret-value-long-enough-for-config-check',
    };
    const routes = [
      ['POST', 'http://localhost/workflows/test'],
      ['GET', 'http://localhost/workflows/test/example-run'],
    ];

    for (const [method, url] of routes) {
      const response = await handler.fetch(new Request(url, {
        method,
        headers: method === 'POST' ? { 'content-type': 'application/json' } : {},
        body: method === 'POST' ? '{}' : null,
      }), env);
      assert.strictEqual(response.status, 503, `${method} ${new URL(url).pathname}`);
      const body = await jsonBody(response);
      assert.strictEqual(body.error.code, 'WORKFLOW_TRIGGER_NOT_IMPLEMENTED');
      assert.strictEqual(body.error.retryable, false);
    }
  });

  it('validates legacy test-trigger content type and JSON object body', async () => {
    const wrongType = await handler.fetch(new Request('http://localhost/workflows/test', {
      method: 'POST',
      headers: { 'content-type': 'text/plain' },
      body: '{}',
    }), {});
    assert.strictEqual(wrongType.status, 400);
    assert.strictEqual((await jsonBody(wrongType)).error.code, 'INVALID_CONTENT_TYPE');

    const invalidJson = await handler.fetch(new Request('http://localhost/workflows/test', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: '{broken',
    }), {});
    assert.strictEqual(invalidJson.status, 400);
    const invalidJsonBody = await jsonBody(invalidJson);
    assert.strictEqual(invalidJsonBody.error.code, 'INVALID_JSON');
    assert.strictEqual(JSON.stringify(invalidJsonBody).includes('Unexpected'), false);

    const arrayBody = await handler.fetch(new Request('http://localhost/workflows/test', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: '[]',
    }), {});
    assert.strictEqual(arrayBody.status, 400);
    assert.strictEqual((await jsonBody(arrayBody)).error.code, 'INVALID_REQUEST_BODY');
  });

  it('keeps health check available while persistent workflow routes are closed', async () => {
    const response = await handler.fetch(new Request('http://localhost/health'), { DB: {} });
    assert.strictEqual(response.status, 200);
  });
});

describe('Workflow CRUD API', () => {
  describe('GET /workflows — список определений', () => {
    it('возвращает пустой список при отсутствии определений', async () => {
      const response = await callHandler('GET', 'http://localhost/workflows')
      assert.strictEqual(response.status, 200)
      const body = await jsonBody(response)
      assert.ok(Array.isArray(body.data.workflows))
      assert.strictEqual(body.data.workflows.length, 0)
    })

    it('возвращает созданные определения', async () => {
      // Сначала создаём одно определение
      const createBody = {
        name: 'Тестовый workflow',
        nodes: [
          { id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } },
        ],
        connections: [],
      }
      const createResp = await callHandler('POST', 'http://localhost/workflows', createBody)
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)
      assert.ok(created.data.id)

      // Затем запрашиваем список
      const listResp = await callHandler('GET', 'http://localhost/workflows')
      assert.strictEqual(listResp.status, 200)
      const listBody = await jsonBody(listResp)
      assert.strictEqual(listBody.data.workflows.length, 1)
      assert.strictEqual(listBody.data.workflows[0].name, 'Тестовый workflow')
      assert.strictEqual(listBody.data.workflows[0].version, 1)
    })
  })

  describe('POST /workflows — создание определения', () => {
    it('создаёт определение и возвращает 201', async () => {
      const body = {
        name: 'Мой workflow',
        nodes: [
          { id: 'n1', type: 'delay', name: 'Пауза', config: { seconds: 5 } },
        ],
        connections: [],
      }
      const response = await callHandler('POST', 'http://localhost/workflows', body)
      assert.strictEqual(response.status, 201)
      const data = await jsonBody(response)
      assert.ok(data.data.id)
      assert.strictEqual(data.data.name, 'Мой workflow')
      assert.strictEqual(data.data.version, 1)
      assert.strictEqual(data.data.createdAt, data.data.updatedAt)
      assert.match(data.data.id, /^wf_/)
    })

    it('возвращает 400 при невалидном JSON', async () => {
      const request = new Request('http://localhost/workflows', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: 'not json',
      })
      const response = await handler.fetch(request, {})
      assert.strictEqual(response.status, 400)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'INVALID_JSON')
      assert.strictEqual(body.error.retryable, false)
    })

    it('возвращает 400 при неверном Content-Type', async () => {
      const response = await callHandler(
        'POST',
        'http://localhost/workflows',
        { name: 'test', nodes: [], connections: [] },
        'text/plain'
      )
      assert.strictEqual(response.status, 400)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'INVALID_CONTENT_TYPE')
    })

    it('возвращает 400 при отсутствующем name', async () => {
      const response = await callHandler('POST', 'http://localhost/workflows', {
        name: '',
        nodes: [],
        connections: [],
      })
      assert.strictEqual(response.status, 400)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'INVALID_NAME')
    })

    it('возвращает 400 при отсутствующих nodes', async () => {
      const response = await callHandler('POST', 'http://localhost/workflows', {
        name: 'test',
        nodes: undefined,
        connections: [],
      })
      assert.strictEqual(response.status, 400)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'INVALID_NODES')
    })

    it('возвращает 400 при отсутствующих connections', async () => {
      const response = await callHandler('POST', 'http://localhost/workflows', {
        name: 'test',
        nodes: [],
        connections: undefined,
      })
      assert.strictEqual(response.status, 400)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'INVALID_CONNECTIONS')
    })

    it('возвращает 400 при некорректном графе (цикл)', async () => {
      const response = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Циклический workflow',
        nodes: [
          { id: 'n1', type: 'http-request', name: 'A', config: {} },
          { id: 'n2', type: 'delay', name: 'B', config: {} },
        ],
        connections: [
          { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' },
          { id: 'c2', sourceNodeId: 'n2', targetNodeId: 'n1' },
        ],
      })
      assert.strictEqual(response.status, 400)
      const body = await jsonBody(response)
      assert.ok(body.error.code === 'CYCLE_DETECTED' || body.error.code === 'UNKNOWN_NODE_TYPE')
    })

    it('возвращает 400 при неизвестном типе узла', async () => {
      const response = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Плохой тип',
        nodes: [
          { id: 'n1', type: 'unknown-type', name: 'Bad', config: {} },
        ],
        connections: [],
      })
      assert.strictEqual(response.status, 400)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'UNKNOWN_NODE_TYPE')
    })

    it('возвращает 400 при дубликате ID узлов', async () => {
      const response = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Дубликаты',
        nodes: [
          { id: 'n1', type: 'http-request', name: 'A', config: {} },
          { id: 'n1', type: 'delay', name: 'B', config: {} },
        ],
        connections: [],
      })
      assert.strictEqual(response.status, 400)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'DUPLICATE_NODE_ID')
    })
  })

  describe('POST /workflows — неподдерживаемые типы узлов', () => {
    const unsupportedTypes = [
      'http-request',
      'ai-prompt',
      'telegram-send',
      'webhook',
    ]

    for (const unsupportedType of unsupportedTypes) {
      it(`отклоняет тип узла "${unsupportedType}" при создании workflow`, async () => {
        const response = await callHandler('POST', 'http://localhost/workflows', {
          name: 'Unsupported type test',
          nodes: [{ id: 'n1', type: unsupportedType, name: 'Bad', config: {} }],
          connections: [],
        })
        assert.strictEqual(response.status, 400)
        const body = await jsonBody(response)
        assert.strictEqual(body.error.code, 'UNKNOWN_NODE_TYPE')
        assert.ok(body.error.message.includes(unsupportedType))
      })
    }

    it('не создаёт run для workflow с неподдерживаемым типом узла', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Unsupported run test',
        nodes: [{ id: 'n1', type: 'ai-prompt', name: 'Bad', config: {} }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 400)

      // run не может быть создан, так как workflow не существует
      const runResp = await callHandler(
        'POST',
        'http://localhost/workflows/wf_nonexistent/runs',
        { input: {} }
      )
      assert.strictEqual(runResp.status, 404)
    })

    it('отклоняет неподдерживаемый тип при обновлении workflow', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'For update test',
        nodes: [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)

      const updateResp = await callHandler('PUT', `http://localhost/workflows/${created.data.id}`, {
        name: 'Updated',
        nodes: [{ id: 'n1', type: 'webhook', name: 'Bad', config: {} }],
        connections: [],
      })
      assert.strictEqual(updateResp.status, 400)
      const body = await jsonBody(updateResp)
      assert.strictEqual(body.error.code, 'UNKNOWN_NODE_TYPE')
      assert.ok(body.error.message.includes('webhook'))
    })
  })

  describe('GET /workflows/:id — получение определения', () => {
    it('возвращает 200 и определение по существующему ID', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Для чтения',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)

      const getResp = await callHandler('GET', `http://localhost/workflows/${created.data.id}`)
      assert.strictEqual(getResp.status, 200)
      const getBody = await jsonBody(getResp)
      assert.strictEqual(getBody.data.id, created.data.id)
      assert.strictEqual(getBody.data.name, 'Для чтения')
    })

    it('возвращает 404 при неизвестном ID', async () => {
      const response = await callHandler('GET', 'http://localhost/workflows/nonexistent-id')
      assert.strictEqual(response.status, 404)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'WORKFLOW_NOT_FOUND')
      assert.strictEqual(body.error.retryable, false)
    })
  })

  describe('PUT /workflows/:id — обновление определения', () => {
    it('обновляет определение и увеличивает версию', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Исходное',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)
      assert.strictEqual(created.data.version, 1)

      const updateResp = await callHandler('PUT', `http://localhost/workflows/${created.data.id}`, {
        name: 'Обновлённое',
        nodes: [
          { id: 'n1', type: 'delay', name: 'Пауза', config: { seconds: 10 } },
          { id: 'n2', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } },
        ],
        connections: [],
      })
      assert.strictEqual(updateResp.status, 200)
      const updated = await jsonBody(updateResp)
      assert.strictEqual(updated.data.id, created.data.id)
      assert.strictEqual(updated.data.name, 'Обновлённое')
      assert.strictEqual(updated.data.version, 2)
      assert.strictEqual(updated.data.createdAt, created.data.createdAt)
      assert.ok(updated.data.updatedAt)
    })

    it('возвращает 404 при обновлении несуществующего ID', async () => {
      const response = await callHandler('PUT', 'http://localhost/workflows/nonexistent-id', {
        name: 'test',
        nodes: [],
        connections: [],
      })
      assert.strictEqual(response.status, 404)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'WORKFLOW_NOT_FOUND')
    })

    it('не позволяет изменить id через обновление', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Тест ID',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      const created = await jsonBody(createResp)

      const updateResp = await callHandler('PUT', `http://localhost/workflows/${created.data.id}`, {
        id: 'new-id',
        name: 'Переименовано',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      assert.strictEqual(updateResp.status, 200)
      const updated = await jsonBody(updateResp)
      assert.strictEqual(updated.data.id, created.data.id)
    })
  })

  describe('Методы и существующие endpoint', () => {
    it('возвращает 405 для неподдерживаемого метода на /workflows', async () => {
      const response = await callHandler('DELETE', 'http://localhost/workflows')
      assert.strictEqual(response.status, 405)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'METHOD_NOT_ALLOWED')
    })

    it('возвращает 405 для неподдерживаемого метода на /workflows/:id', async () => {
      const response = await callHandler('DELETE', 'http://localhost/workflows/some-id')
      assert.strictEqual(response.status, 405)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'METHOD_NOT_ALLOWED')
    })

    it('существующий GET /health всё ещё работает', async () => {
      const response = await callHandler('GET', 'http://localhost/health')
      assert.strictEqual(response.status, 200)
      const body = await jsonBody(response)
      assert.strictEqual(body.status, 'ok')
      assert.strictEqual(body.service, 'ai-automation-hub-backend')
    })
  })

  describe('POST /workflows/:id/runs — создание запуска', () => {
    it('создаёт запуск существующего workflow и возвращает 200', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Для запуска',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)

      const runResp = await callHandler(
        'POST',
        `http://localhost/workflows/${created.data.id}/runs`,
        { input: { key: 'value' } }
      )
      assert.strictEqual(runResp.status, 200)
      const run = await jsonBody(runResp)
      assert.ok(run.data.id)
      assert.strictEqual(run.data.workflowId, created.data.id)
      assert.strictEqual(run.data.workflowVersion, created.data.version)
      assert.strictEqual(run.data.status, 'completed')
      assert.strictEqual(run.data.input.key, 'value')
      assert.ok(run.data.createdAt)
      assert.ok(run.data.startedAt)
      assert.ok(run.data.finishedAt)
      assert.strictEqual(run.data.steps.length, 1)
      assert.strictEqual(run.data.steps[0].status, 'completed')
    })

    it('возвращает 404 при запуске неизвестного workflow', async () => {
      const response = await callHandler(
        'POST',
        'http://localhost/workflows/unknown-id/runs',
        { input: {} }
      )
      assert.strictEqual(response.status, 404)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'WORKFLOW_NOT_FOUND')
      assert.strictEqual(body.error.retryable, false)
    })

    it('не создаёт запуск для workflow с невалидным графом', async () => {
      // Сначала пробуем создать workflow с циклом — должно быть 400
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Циклический workflow',
        nodes: [
          { id: 'n1', type: 'http-request', name: 'A', config: {} },
          { id: 'n2', type: 'delay', name: 'B', config: {} },
        ],
        connections: [
          { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' },
          { id: 'c2', sourceNodeId: 'n2', targetNodeId: 'n1' },
        ],
      })
      assert.strictEqual(createResp.status, 400)
      const body = await jsonBody(createResp)
      assert.ok(
        body.error.code === 'CYCLE_DETECTED' ||
          body.error.code === 'UNKNOWN_NODE_TYPE'
      )

      // Попытка запустить несуществующий workflow (создание не удалось)
      const runResp = await callHandler(
        'POST',
        'http://localhost/workflows/nonexistent-id/runs',
        { input: {} }
      )
      assert.strictEqual(runResp.status, 404)
      const runBody = await jsonBody(runResp)
      assert.strictEqual(runBody.error.code, 'WORKFLOW_NOT_FOUND')
    })

    it('связан с правильной версией определения workflow', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Версионированный',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)
      assert.strictEqual(created.data.version, 1)

      const runResp = await callHandler(
        'POST',
        `http://localhost/workflows/${created.data.id}/runs`,
        { input: {} }
      )
      assert.strictEqual(runResp.status, 200)
      const run = await jsonBody(runResp)
      assert.strictEqual(run.data.workflowVersion, 1)
    })

    it('не меняет версию запуска при изменении определения workflow', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Для изоляции',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)

      const runResp = await callHandler(
        'POST',
        `http://localhost/workflows/${created.data.id}/runs`,
        { input: {} }
      )
      assert.strictEqual(runResp.status, 200)
      const run = await jsonBody(runResp)
      assert.strictEqual(run.data.workflowVersion, 1)

      // Изменяем определение workflow
      await callHandler('PUT', `http://localhost/workflows/${created.data.id}`, {
        name: 'Изменённый',
        nodes: [
          { id: 'n1', type: 'delay', name: 'Пауза', config: { seconds: 10 } },
          { id: 'n2', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } },
        ],
        connections: [],
      })

      // Запуск всё ещё связан со старой версией
      const runResp2 = await callHandler(
        'GET',
        `http://localhost/runs/${run.data.id}`
      )
      assert.strictEqual(runResp2.status, 200)
      const run2 = await jsonBody(runResp2)
      assert.strictEqual(run2.data.workflowVersion, 1)
    })

    it('не выставляет ложный статус success', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Для проверки статуса',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)

      const runResp = await callHandler(
        'POST',
        `http://localhost/workflows/${created.data.id}/runs`,
        { input: {} }
      )
      assert.strictEqual(runResp.status, 200)
      const run = await jsonBody(runResp)
      assert.strictEqual(run.data.status, 'completed')
    })

    it('возвращает 400 при невалидном JSON теле', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Тест JSON',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)

      const request = new Request(
        `http://localhost/workflows/${created.data.id}/runs`,
        {
          method: 'POST',
          headers: { 'content-type': 'application/json' },
          body: 'not json',
        }
      )
      const response = await handler.fetch(request, {})
      assert.strictEqual(response.status, 400)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'INVALID_JSON')
    })
  })

  describe('GET /runs/:id — состояние запуска', () => {
    it('возвращает 200 и состояние существующего запуска', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Для получения статуса',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)

      const runResp = await callHandler(
        'POST',
        `http://localhost/workflows/${created.data.id}/runs`,
        { input: {} }
      )
      assert.strictEqual(runResp.status, 200)
      const run = await jsonBody(runResp)

      const getResp = await callHandler(
        'GET',
        `http://localhost/runs/${run.data.id}`
      )
      assert.strictEqual(getResp.status, 200)
      const getBody = await jsonBody(getResp)
      assert.strictEqual(getBody.data.id, run.data.id)
      assert.strictEqual(getBody.data.status, 'completed')
    })

    it('возвращает 404 при неизвестном ID запуска', async () => {
      const response = await callHandler('GET', 'http://localhost/runs/unknown-id')
      assert.strictEqual(response.status, 404)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'RUN_NOT_FOUND')
      assert.strictEqual(body.error.retryable, false)
    })
  })

  describe('GET /runs/:id/steps — шаги запуска', () => {
    it('возвращает выполненные шаги для нового запуска', async () => {
      const createResp = await callHandler('POST', 'http://localhost/workflows', {
        name: 'Для шагов',
        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: {} }],
        connections: [],
      })
      assert.strictEqual(createResp.status, 201)
      const created = await jsonBody(createResp)

      const runResp = await callHandler(
        'POST',
        `http://localhost/workflows/${created.data.id}/runs`,
        { input: {} }
      )
      assert.strictEqual(runResp.status, 200)
      const run = await jsonBody(runResp)

      const stepsResp = await callHandler(
        'GET',
        `http://localhost/runs/${run.data.id}/steps`
      )
      assert.strictEqual(stepsResp.status, 200)
      const stepsBody = await jsonBody(stepsResp)
      assert.ok(Array.isArray(stepsBody.data))
      assert.strictEqual(stepsBody.data.length, 1)
      assert.strictEqual(stepsBody.data[0].status, 'completed')
      assert.strictEqual(stepsBody.data[0].nodeId, 'n1')
    })

    it('возвращает 404 для неизвестного запуска', async () => {
      const response = await callHandler(
        'GET',
        'http://localhost/runs/unknown-id/steps'
      )
      assert.strictEqual(response.status, 404)
      const body = await jsonBody(response)
      assert.strictEqual(body.error.code, 'RUN_NOT_FOUND')
    })
  })
})
