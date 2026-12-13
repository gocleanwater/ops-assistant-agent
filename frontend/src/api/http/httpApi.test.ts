import { describe, expect, it, vi } from 'vitest'
import { ko } from '@/i18n'
import { ApiError, NETWORK_ERROR_CODE, UNKNOWN_ERROR_CODE } from '../client'
import { createHttpApi } from './httpApi'

const VISITOR = '11111111-2222-4333-8444-555555555555'
const BASE = 'http://localhost:8080'

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

function setup(response: Response | (() => Promise<Response>) = jsonResponse({})) {
  const fetchFn = vi.fn(async () =>
    typeof response === 'function' ? response() : response.clone(),
  )
  const api = createHttpApi(`${BASE}/`, {
    fetchFn: fetchFn as unknown as typeof fetch,
    getVisitorId: () => VISITOR,
  })
  const lastCall = () => {
    const [url, init] = fetchFn.mock.calls.at(-1) as unknown as [string, RequestInit]
    return { url, init, headers: init.headers as Record<string, string> }
  }
  return { api, fetchFn, lastCall }
}

describe('요청 형식', () => {
  it('모든 요청에 X-Visitor-Id를 싣고 baseUrl 끝 /를 지운다', async () => {
    const { api, lastCall } = setup()
    await api.getMeta()
    const { url, init, headers } = lastCall()
    expect(url).toBe(`${BASE}/api/v1/meta`)
    expect(init.method).toBe('GET')
    expect(headers['X-Visitor-Id']).toBe(VISITOR)
    expect(init.body).toBeUndefined()
  })

  it('본문 있는 POST는 JSON Content-Type으로 보낸다', async () => {
    const { api, lastCall } = setup()
    await api.movePost('P-1', { target: 'OTHER' } as never)
    const { url, init, headers } = lastCall()
    expect(url).toBe(`${BASE}/api/v1/posts/P-1/move`)
    expect(init.method).toBe('POST')
    expect(headers['Content-Type']).toBe('application/json')
    expect(init.body).toBe(JSON.stringify({ target: 'OTHER' }))
  })

  it('본문 없는 POST는 본문과 Content-Type을 보내지 않는다', async () => {
    const { api, lastCall } = setup()
    await api.playPendingPost('Q-021')
    const { url, init, headers } = lastCall()
    expect(url).toBe(`${BASE}/api/v1/pending-posts/Q-021/play`)
    expect(init.method).toBe('POST')
    expect(init.body).toBeUndefined()
    expect(headers['Content-Type']).toBeUndefined()
  })
})

describe('경로와 쿼리', () => {
  it('조항 ID의 #은 %23으로 보낸다', async () => {
    const { api, lastCall } = setup()
    await api.getClause('MAN-1#3.2')
    expect(lastCall().url).toBe(`${BASE}/api/v1/manual/clauses/MAN-1%233.2`)
  })

  it('snapshot은 at=basis를 붙인다', async () => {
    const { api, lastCall } = setup()
    await api.getIssueSnapshot('ISS-001')
    expect(lastCall().url).toBe(`${BASE}/api/v1/issues/ISS-001/snapshot?at=basis`)
  })

  it('posts 쿼리는 값이 있을 때만 붙인다', async () => {
    const { api, lastCall } = setup()
    await api.getIssuePosts('ISS-001')
    expect(lastCall().url).toBe(`${BASE}/api/v1/issues/ISS-001/posts`)
    await api.getIssuePosts('ISS-001', {
      page: 0,
      size: 20,
      missingInfoKey: 'DEVICE',
      at: 'basis',
    })
    expect(lastCall().url).toBe(
      `${BASE}/api/v1/issues/ISS-001/posts?page=0&size=20&missingInfoKey=DEVICE&at=basis`,
    )
  })

  it('holds와 ungrouped는 page, size를 붙인다', async () => {
    const { api, lastCall } = setup()
    await api.getHolds('com.x', { page: 1, size: 5 })
    expect(lastCall().url).toBe(`${BASE}/api/v1/apps/com.x/holds?page=1&size=5`)
    await api.getUngrouped('com.x')
    expect(lastCall().url).toBe(`${BASE}/api/v1/apps/com.x/ungrouped`)
  })

  it('not-grouped는 ungrouped와 같은 방식으로 page, size를 붙인다', async () => {
    const { api, lastCall } = setup()
    await api.getNotGrouped('com.x')
    expect(lastCall().url).toBe(`${BASE}/api/v1/apps/com.x/not-grouped`)
    await api.getNotGrouped('com.x', { page: 2, size: 5 })
    expect(lastCall().url).toBe(`${BASE}/api/v1/apps/com.x/not-grouped?page=2&size=5`)
  })

  it('나머지 엔드포인트 경로', async () => {
    const { api, lastCall } = setup()
    const cases: Array<[() => Promise<unknown>, string, string]> = [
      [() => api.getTimeline('com.x'), 'GET', '/apps/com.x/timeline'],
      [() => api.getIssue('I 1'), 'GET', '/issues/I%201'],
      [() => api.getIssueOptions('com.x'), 'GET', '/apps/com.x/issues'],
      [() => api.getDraft('D-1'), 'GET', '/drafts/D-1'],
      [() => api.decideDraft('D-1', { action: 'APPROVE' } as never), 'POST', '/drafts/D-1/decision'],
      [() => api.registerReleaseNote('U-1'), 'POST', '/updates/U-1/release-note/register'],
      [() => api.getPrepCard('U-1'), 'GET', '/updates/U-1/prep-card'],
      [() => api.decidePrepCardItem('PI-1', { action: 'APPROVE' } as never), 'POST', '/prep-card-items/PI-1/decision'],
      [() => api.approveAllPrepCard('PC-1'), 'POST', '/prep-cards/PC-1/approve-all'],
    ]
    for (const [call, method, path] of cases) {
      await call()
      expect(lastCall().url).toBe(`${BASE}/api/v1${path}`)
      expect(lastCall().init.method).toBe(method)
    }
  })
})

describe('응답과 오류', () => {
  it('성공 본문을 JSON으로 돌려준다', async () => {
    const { api } = setup(jsonResponse({ hello: 'world' }))
    await expect(api.getMeta()).resolves.toEqual({ hello: 'world' })
  })

  it('409 본문을 ApiError로 바꾼다', async () => {
    const { api } = setup(
      jsonResponse({ code: 'COUNTS_CHANGED', message: '건수가 바뀌었습니다. 다시 확인해 주세요.' }, 409),
    )
    const error = await api.getDraft('D-1').catch((e) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error.status).toBe(409)
    expect(error.code).toBe('COUNTS_CHANGED')
    expect(error.message).toBe('건수가 바뀌었습니다. 다시 확인해 주세요.')
  })

  it('형식이 아닌 오류 본문은 UNKNOWN과 기본 문구가 된다', async () => {
    for (const res of [
      new Response('<html>oops</html>', { status: 502 }),
      jsonResponse({ error: 'x' }, 500),
    ]) {
      const { api } = setup(res)
      const error = await api.getMeta().catch((e) => e)
      expect(error).toBeInstanceOf(ApiError)
      expect(error.status).toBe(res.status)
      expect(error.code).toBe(UNKNOWN_ERROR_CODE)
      expect(error.message).toBe(ko['error.loadFailedMessage'])
    }
  })

  it('네트워크 실패는 status 0의 NETWORK 오류다', async () => {
    const { api } = setup(() => Promise.reject(new TypeError('failed')))
    const error = await api.getMeta().catch((e) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error.status).toBe(0)
    expect(error.code).toBe(NETWORK_ERROR_CODE)
    expect(error.message).toBe(ko['error.loadFailedMessage'])
  })

  it('204는 본문을 읽지 않는다', async () => {
    const json = vi.fn()
    const response = { ok: true, status: 204, json } as unknown as Response
    const { api } = setup(() => Promise.resolve(response))
    await expect(api.resetVisitor()).resolves.toBeUndefined()
    expect(json).not.toHaveBeenCalled()
  })
})

class FakeEventSource {
  listeners = new Map<string, Array<(e: Event) => void>>()
  close = vi.fn()
  url: string
  constructor(url: string) {
    this.url = url
  }
  addEventListener(name: string, fn: (e: Event) => void) {
    this.listeners.set(name, [...(this.listeners.get(name) ?? []), fn])
  }
  emit(name: string, data?: unknown) {
    const event =
      data === undefined ? new Event(name) : new MessageEvent(name, { data: typeof data === 'string' ? data : JSON.stringify(data) })
    for (const fn of this.listeners.get(name) ?? []) fn(event)
  }
}

function setupRun() {
  let source!: FakeEventSource
  const api = createHttpApi(BASE, {
    fetchFn: vi.fn() as unknown as typeof fetch,
    getVisitorId: () => VISITOR,
    createEventSource: (url) => {
      source = new FakeEventSource(url)
      return source as unknown as EventSource
    },
  })
  const calls: string[] = []
  const handlers = {
    onStarted: vi.fn(() => calls.push('started')),
    onStep: vi.fn(() => calls.push('step')),
    onCompleted: vi.fn(() => calls.push('completed')),
    onFailed: vi.fn(() => calls.push('failed')),
    onDisconnected: vi.fn(() => calls.push('disconnected')),
  }
  const unsubscribe = api.subscribeRun('RUN-1', handlers as never)
  return { source, handlers, calls, unsubscribe }
}

describe('subscribeRun', () => {
  it('SSE URL에 visitorId 쿼리를 붙인다', () => {
    const { source } = setupRun()
    expect(source.url).toBe(`${BASE}/api/v1/runs/RUN-1/events?visitorId=${VISITOR}`)
  })

  it('정상 흐름은 순서대로 핸들러를 부르고 마지막에 close한다', () => {
    const { source, handlers, calls } = setupRun()
    source.emit('run.started', { runId: 'RUN-1', steps: [] })
    source.emit('step.completed', { seq: 1, step: 'TYPE' })
    expect(source.close).not.toHaveBeenCalled()
    source.emit('run.completed', { runId: 'RUN-1', applied: true })
    expect(calls).toEqual(['started', 'step', 'completed'])
    expect(handlers.onStep).toHaveBeenCalledWith({ seq: 1, step: 'TYPE' })
    expect(source.close).toHaveBeenCalledTimes(1)
  })

  it('run.failed도 핸들러를 부르고 close한다', () => {
    const { source, handlers } = setupRun()
    source.emit('run.failed', { runId: 'RUN-1', message: '끊김' })
    expect(handlers.onFailed).toHaveBeenCalledWith({ runId: 'RUN-1', message: '끊김' })
    expect(source.close).toHaveBeenCalledTimes(1)
  })

  it('종료 전 error는 close 뒤 onDisconnected를 한 번만 부른다', () => {
    const { source, handlers } = setupRun()
    source.emit('step.completed', { seq: 1 })
    source.emit('error')
    source.emit('error')
    expect(source.close).toHaveBeenCalled()
    expect(handlers.onDisconnected).toHaveBeenCalledTimes(1)
  })

  it('종료 뒤 error는 무시한다', () => {
    const { source, handlers } = setupRun()
    source.emit('run.completed', { runId: 'RUN-1' })
    source.emit('error')
    expect(handlers.onDisconnected).not.toHaveBeenCalled()
  })

  it('해제 뒤에는 이벤트를 무시한다', () => {
    const { source, handlers, unsubscribe } = setupRun()
    unsubscribe()
    expect(source.close).toHaveBeenCalledTimes(1)
    source.emit('step.completed', { seq: 1 })
    source.emit('run.completed', { runId: 'RUN-1' })
    source.emit('error')
    expect(handlers.onStep).not.toHaveBeenCalled()
    expect(handlers.onCompleted).not.toHaveBeenCalled()
    expect(handlers.onDisconnected).not.toHaveBeenCalled()
  })

  it('data가 JSON이 아니면 끊긴 것으로 처리한다', () => {
    const { source, handlers } = setupRun()
    source.emit('step.completed', 'not json')
    expect(source.close).toHaveBeenCalledTimes(1)
    expect(handlers.onDisconnected).toHaveBeenCalledTimes(1)
    expect(handlers.onStep).not.toHaveBeenCalled()
  })
})
