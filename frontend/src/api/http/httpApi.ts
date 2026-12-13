// 실제 Spring을 부르는 ApiClient 구현 (docs/planning/04-api.md 1부)

import {
  ApiError,
  LOAD_FAILED_MESSAGE,
  NETWORK_ERROR_CODE,
  UNKNOWN_ERROR_CODE,
  type ApiClient,
  type PageQuery,
  type RunHandlers,
} from '../client'
import type {
  ApiErrorBody,
  IssuePostsQuery,
  RunCompleted,
  RunFailed,
  RunStarted,
  StepCompleted,
} from '../types'
import { VISITOR_ID_HEADER, getVisitorId as defaultGetVisitorId } from '../visitor'

const API_PREFIX = '/api/v1'
const JSON_CONTENT_TYPE = 'application/json'
const NO_CONTENT_STATUS = 204

const EVENT_RUN_STARTED = 'run.started'
const EVENT_STEP_COMPLETED = 'step.completed'
const EVENT_RUN_COMPLETED = 'run.completed'
const EVENT_RUN_FAILED = 'run.failed'
const EVENT_ERROR = 'error'

export interface HttpApiDeps {
  fetchFn?: typeof fetch
  createEventSource?: (url: string) => EventSource
  getVisitorId?: () => string
}

type QueryValue = string | number | undefined

function buildQuery(params: Record<string, QueryValue>): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined) {
      search.set(key, String(value))
    }
  }
  const text = search.toString()
  return text === '' ? '' : `?${text}`
}

function isErrorBody(value: unknown): value is ApiErrorBody {
  if (typeof value !== 'object' || value === null) {
    return false
  }
  const body = value as Record<string, unknown>
  return typeof body.code === 'string' && typeof body.message === 'string'
}

async function toApiError(response: Response): Promise<ApiError> {
  try {
    const body: unknown = await response.json()
    if (isErrorBody(body)) {
      return new ApiError(response.status, body.code, body.message)
    }
  } catch {
    // 본문이 JSON이 아니면 아래 기본 오류로 처리한다.
  }
  return new ApiError(response.status, UNKNOWN_ERROR_CODE, LOAD_FAILED_MESSAGE)
}

export function createHttpApi(baseUrl: string, deps: HttpApiDeps = {}): ApiClient {
  const base = `${baseUrl.replace(/\/+$/, '')}${API_PREFIX}`
  const fetchFn = deps.fetchFn ?? ((...args: Parameters<typeof fetch>) => fetch(...args))
  const createEventSource = deps.createEventSource ?? ((url: string) => new EventSource(url))
  const getVisitorId = deps.getVisitorId ?? defaultGetVisitorId

  async function request<T>(method: 'GET' | 'POST', path: string, body?: unknown): Promise<T> {
    const headers: Record<string, string> = { [VISITOR_ID_HEADER]: getVisitorId() }
    const init: RequestInit = { method, headers }
    if (body !== undefined) {
      headers['Content-Type'] = JSON_CONTENT_TYPE
      init.body = JSON.stringify(body)
    }

    let response: Response
    try {
      response = await fetchFn(`${base}${path}`, init)
    } catch {
      throw new ApiError(0, NETWORK_ERROR_CODE, LOAD_FAILED_MESSAGE)
    }

    if (!response.ok) {
      throw await toApiError(response)
    }
    if (response.status === NO_CONTENT_STATUS) {
      return undefined as T
    }
    try {
      return (await response.json()) as T
    } catch {
      throw new ApiError(response.status, UNKNOWN_ERROR_CODE, LOAD_FAILED_MESSAGE)
    }
  }

  const id = encodeURIComponent
  const pageQuery = (query?: PageQuery) =>
    buildQuery({ page: query?.page, size: query?.size })

  return {
    getMeta: () => request('GET', '/meta'),
    resetVisitor: () => request('POST', '/visitor/reset'),

    getTimeline: (packageId) => request('GET', `/apps/${id(packageId)}/timeline`),

    getIssue: (issueId) => request('GET', `/issues/${id(issueId)}`),
    getIssueSnapshot: (issueId) =>
      request('GET', `/issues/${id(issueId)}/snapshot${buildQuery({ at: 'basis' })}`),
    getIssuePosts: (issueId, query?: IssuePostsQuery) =>
      request(
        'GET',
        `/issues/${id(issueId)}/posts${buildQuery({
          page: query?.page,
          size: query?.size,
          missingInfoKey: query?.missingInfoKey,
          at: query?.at,
        })}`,
      ),
    getHolds: (packageId, query) =>
      request('GET', `/apps/${id(packageId)}/holds${pageQuery(query)}`),
    getUngrouped: (packageId, query) =>
      request('GET', `/apps/${id(packageId)}/ungrouped${pageQuery(query)}`),
    getNotGrouped: (packageId, query) =>
      request('GET', `/apps/${id(packageId)}/not-grouped${pageQuery(query)}`),
    getIssueOptions: (packageId) => request('GET', `/apps/${id(packageId)}/issues`),
    movePost: (postId, body) => request('POST', `/posts/${id(postId)}/move`, body),
    getClause: (clauseId) => request('GET', `/manual/clauses/${id(clauseId)}`),

    getDraft: (draftId) => request('GET', `/drafts/${id(draftId)}`),
    decideDraft: (draftId, body) => request('POST', `/drafts/${id(draftId)}/decision`, body),

    registerReleaseNote: (updateId) =>
      request('POST', `/updates/${id(updateId)}/release-note/register`),
    getPrepCard: (updateId) => request('GET', `/updates/${id(updateId)}/prep-card`),
    decidePrepCardItem: (itemId, body) =>
      request('POST', `/prep-card-items/${id(itemId)}/decision`, body),
    approveAllPrepCard: (cardId) => request('POST', `/prep-cards/${id(cardId)}/approve-all`),

    playPendingPost: (postId) => request('POST', `/pending-posts/${id(postId)}/play`),

    subscribeRun(runId: string, handlers: RunHandlers): () => void {
      const url = `${base}/runs/${id(runId)}/events${buildQuery({ visitorId: getVisitorId() })}`
      const source = createEventSource(url)
      // 해제, 종료 이벤트, 끊김 중 먼저 온 것 하나만 처리한다.
      let finished = false

      const finish = () => {
        finished = true
        source.close()
      }

      // data를 해석해 핸들러에 넘긴다. JSON이 아니면 끊긴 것으로 본다.
      const listen = <T>(name: string, onData: (data: T) => void, terminal: boolean) => {
        source.addEventListener(name, (event) => {
          if (finished) return
          let data: T
          try {
            data = JSON.parse((event as MessageEvent<string>).data) as T
          } catch {
            finish()
            handlers.onDisconnected()
            return
          }
          if (terminal) finish()
          onData(data)
        })
      }

      listen<RunStarted>(EVENT_RUN_STARTED, (d) => handlers.onStarted?.(d), false)
      listen<StepCompleted>(EVENT_STEP_COMPLETED, (d) => handlers.onStep?.(d), false)
      listen<RunCompleted>(EVENT_RUN_COMPLETED, (d) => handlers.onCompleted(d), true)
      listen<RunFailed>(EVENT_RUN_FAILED, (d) => handlers.onFailed(d), true)

      source.addEventListener(EVENT_ERROR, () => {
        if (finished) return
        // EventSource는 스스로 다시 붙으므로 반드시 닫는다.
        finish()
        handlers.onDisconnected()
      })

      return () => {
        finished = true
        source.close()
      }
    },
  }
}
