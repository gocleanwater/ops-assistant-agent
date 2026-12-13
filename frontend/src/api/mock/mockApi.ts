// 백엔드가 없을 때 쓰는 가짜 ApiClient. 계산은 mockServer.ts가 하고, 여기서는
// 응답 지연, 깊은 복사, 재생 스트림(SSE 흉내)과 일부러 만드는 재생 실패(runFault)를 맡는다.

import type { ApiClient, RunHandlers } from '../client'
import type { RunStarted } from '../types'
import { getVisitorId as defaultGetVisitorId } from '../visitor'
import { RUN_LABEL } from './fixtures'
import { MockServer, RUN_FAILED_MESSAGE } from './mockServer'

/** 재생 실패 흉내. 다음 재생 한 번에만 적용한다 */
export type MockRunFault =
  | 'DISCONNECT_BEFORE_APPLY'
  | 'DISCONNECT_AFTER_APPLY'
  | 'RUN_FAILED'

export interface MockApiOptions {
  /** 요청마다 기다리는 시간(ms). 0 이하면 기다리지 않는다 */
  latencyMs?: number
  /** 재생 단계 사이 간격(ms) */
  stepGapMs?: number
  storage?: Storage
  now?: () => Date
  getVisitorId?: () => string
  runFault?: MockRunFault | null
}

export const DEFAULT_LATENCY_MS = 150
export const DEFAULT_STEP_GAP_MS = 700
/** runFault의 끊김·실패가 일어나는 시점(보낸 단계 수) */
export const FAULT_AFTER_STEPS = 2
export const RUN_NOT_FOUND_MESSAGE = '재생할 과정을 찾지 못했습니다.'

function clone<T>(value: T): T {
  return value === undefined ? value : (JSON.parse(JSON.stringify(value)) as T)
}

function wait(ms: number): Promise<void> {
  if (ms <= 0) return Promise.resolve()
  return new Promise((resolve) => setTimeout(resolve, ms))
}

export function createMockApi(options: MockApiOptions = {}): ApiClient {
  const latencyMs = options.latencyMs ?? DEFAULT_LATENCY_MS
  const stepGapMs = options.stepGapMs ?? DEFAULT_STEP_GAP_MS
  const server = new MockServer({
    storage: options.storage ?? localStorage,
    now: options.now ?? (() => new Date()),
    getVisitorId: options.getVisitorId ?? defaultGetVisitorId,
  })
  let pendingFault: MockRunFault | null = options.runFault ?? null

  /** 지연 뒤 계산하고 깊은 복사본을 준다. 실패는 ApiError로 던져진다 */
  async function respond<T>(compute: () => T): Promise<T> {
    await wait(latencyMs)
    return clone(compute())
  }

  function subscribeRun(runId: string, handlers: RunHandlers): () => void {
    const timers: ReturnType<typeof setTimeout>[] = []
    let active = true
    const stop = () => {
      active = false
      for (const timer of timers) clearTimeout(timer)
      timers.length = 0
    }
    const schedule = (task: () => void, delayMs: number) => {
      timers.push(
        setTimeout(() => {
          if (active) task()
        }, Math.max(0, delayMs)),
      )
    }
    /** 종료 이벤트는 정확히 하나만 부른다 */
    const finish = (notify: () => void) => {
      stop()
      notify()
    }

    const script = server.describeRun(runId)
    if (!script) {
      schedule(
        () =>
          finish(() =>
            handlers.onFailed({ runId, message: RUN_NOT_FOUND_MESSAGE }),
          ),
        0,
      )
      return stop
    }

    const fault = pendingFault
    pendingFault = null
    const steps = script.steps
    const started: RunStarted = {
      runId,
      kind: script.kind,
      replay: true,
      label: RUN_LABEL,
      steps: steps.map((step) => step.step),
    }

    const emitStep = (index: number) => {
      schedule(() => {
        handlers.onStep?.(clone(steps[index]))
        if (!active) return
        const sent = index + 1
        if (sent === FAULT_AFTER_STEPS && fault === 'DISCONNECT_BEFORE_APPLY') {
          finish(() => handlers.onDisconnected())
          return
        }
        if (sent === FAULT_AFTER_STEPS && fault === 'RUN_FAILED') {
          finish(() => handlers.onFailed({ runId, message: RUN_FAILED_MESSAGE }))
          return
        }
        if (sent < steps.length) {
          emitStep(index + 1)
          return
        }
        let completed
        try {
          completed = server.completeRun(runId)
        } catch {
          finish(() => handlers.onFailed({ runId, message: RUN_FAILED_MESSAGE }))
          return
        }
        if (fault === 'DISCONNECT_AFTER_APPLY') {
          finish(() => handlers.onDisconnected())
          return
        }
        const event = clone(completed)
        finish(() => handlers.onCompleted(event))
      }, stepGapMs)
    }

    schedule(() => {
      handlers.onStarted?.(clone(started))
      if (!active) return
      emitStep(0)
    }, latencyMs)

    return stop
  }

  return {
    getMeta: () => respond(() => server.getMeta()),
    resetVisitor: () => respond(() => server.resetVisitor()),
    getTimeline: (packageId) => respond(() => server.getTimeline(packageId)),
    getIssue: (issueId) => respond(() => server.getIssue(issueId)),
    getIssueSnapshot: (issueId) =>
      respond(() => server.getIssueSnapshot(issueId)),
    getIssuePosts: (issueId, query) =>
      respond(() => server.getIssuePosts(issueId, query)),
    getHolds: (packageId, query) =>
      respond(() => server.getHolds(packageId, query)),
    getUngrouped: (packageId, query) =>
      respond(() => server.getUngrouped(packageId, query)),
    // 계약에 없는 목록이라 가짜 응답 모드에서만 보인다. 실제 서버에서 쓰려면 04-api 변경이 먼저다.
    getNotGrouped: (packageId, query) =>
      respond(() => server.getNotGrouped(packageId, query)),
    getIssueOptions: (packageId) =>
      respond(() => server.getIssueOptions(packageId)),
    movePost: (postId, request) =>
      respond(() => server.movePost(postId, clone(request))),
    getClause: (clauseId) => respond(() => server.getClause(clauseId)),
    getDraft: (draftId) => respond(() => server.getDraft(draftId)),
    decideDraft: (draftId, request) =>
      respond(() => server.decideDraft(draftId, clone(request))),
    registerReleaseNote: (updateId) =>
      respond(() => server.registerReleaseNote(updateId)),
    getPrepCard: (updateId) => respond(() => server.getPrepCard(updateId)),
    decidePrepCardItem: (itemId, request) =>
      respond(() => server.decidePrepCardItem(itemId, clone(request))),
    approveAllPrepCard: (cardId) =>
      respond(() => server.approveAllPrepCard(cardId)),
    playPendingPost: (postId) =>
      respond(() => server.playPendingPost(postId)),
    subscribeRun,
  }
}
