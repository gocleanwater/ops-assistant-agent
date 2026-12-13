import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, type ApiClient, type RunHandlers } from '../client'
import type {
  PostRunCompleted,
  PrepCardRunCompleted,
  RegisteredPrepCard,
  RunCompleted,
  RunFailed,
  RunStarted,
  StepCompleted,
  TicketDraft,
} from '../types'
import { isWithin } from './dates'
import {
  CLAUSES,
  COLLECTION_END,
  DEMO_DATE,
  DRAFTS,
  ISSUES,
  MARKET_WINDOWS,
  PACKAGE_ID,
  PENDING_REPLAYS,
  POSTS,
  PREP_CARDS,
  UPDATES,
} from './fixtures'
import { createMockApi, type MockApiOptions } from './mockApi'
import { MOCK_STATE_KEY_PREFIX } from './mockServer'

const VISITOR_ID = '3f2b8c1e-5a4d-4e6f-9b7a-1c2d3e4f5a6b'
const FIXED_NOW = new Date('2026-12-10T09:30:00Z')
const STEP_GAP_MS = 700

function createMemoryStorage(): Storage {
  const map = new Map<string, string>()
  return {
    get length() {
      return map.size
    },
    clear: () => map.clear(),
    getItem: (key: string) => map.get(key) ?? null,
    key: (index: number) => [...map.keys()][index] ?? null,
    removeItem: (key: string) => {
      map.delete(key)
    },
    setItem: (key: string, value: string) => {
      map.set(key, String(value))
    },
  } as Storage
}

function setup(extra: MockApiOptions = {}) {
  const storage = extra.storage ?? createMemoryStorage()
  const options: MockApiOptions = {
    latencyMs: 0,
    stepGapMs: STEP_GAP_MS,
    now: () => FIXED_NOW,
    getVisitorId: () => VISITOR_ID,
    ...extra,
    storage,
  }
  return { api: createMockApi(options), storage, options }
}

async function expectApiError(
  promise: Promise<unknown>,
  status: number,
  code: string,
): Promise<ApiError> {
  const error = await promise.then(
    () => null,
    (reason: unknown) => reason,
  )
  expect(error).toBeInstanceOf(ApiError)
  const apiError = error as ApiError
  expect(apiError.status).toBe(status)
  expect(apiError.code).toBe(code)
  expect(apiError.message.length).toBeGreaterThan(0)
  return apiError
}

interface RunLog {
  started: RunStarted[]
  steps: StepCompleted[]
  completed: RunCompleted[]
  failed: RunFailed[]
  disconnected: number
}

function listen(api: ApiClient, runId: string) {
  const log: RunLog = {
    started: [],
    steps: [],
    completed: [],
    failed: [],
    disconnected: 0,
  }
  const handlers: RunHandlers = {
    onStarted: (event) => log.started.push(event),
    onStep: (event) => log.steps.push(event),
    onCompleted: (event) => log.completed.push(event),
    onFailed: (event) => log.failed.push(event),
    onDisconnected: () => {
      log.disconnected += 1
    },
  }
  const stop = api.subscribeRun(runId, handlers)
  return { log, stop }
}

async function runToEnd(api: ApiClient, runId: string): Promise<RunLog> {
  const { log } = listen(api, runId)
  await vi.runAllTimersAsync()
  return log
}

async function playPost(api: ApiClient, postId: string) {
  const play = await api.playPendingPost(postId)
  const log = await runToEnd(api, play.runId)
  return { play, log }
}

async function registerAndRun(api: ApiClient, updateId: string) {
  const register = await api.registerReleaseNote(updateId)
  const log = await runToEnd(api, register.runId)
  return { register, log }
}

const UPDATE_PLANNED = 'UPD-livly-3.3.0'
const UPDATE_310 = 'UPD-livly-3.1.0'
const TICKET_001 = 'DRF-ISS-001-TICKET'
const QUESTION_001 = 'DRF-ISS-001-QUESTION'
const RUN_FAILED_TEXT = '재생이 끊겼습니다. 다시 눌러 주세요.'

beforeEach(() => {
  vi.useFakeTimers()
})

afterEach(() => {
  vi.useRealTimers()
})

describe('기본 정보와 공통', () => {
  it('meta는 계약의 값과 반려 사유 다섯 개를 준다', async () => {
    const { api } = setup()
    const meta = await api.getMeta()
    expect(meta.demoDate).toBe('2026-12-04')
    expect(meta.windowDays).toBe(14)
    expect(meta.apps).toEqual([
      {
        packageId: 'jp.cocone.livly',
        nameKo: '리블리 아일랜드',
        nameJa: 'リヴリーアイランド',
        processed: true,
      },
    ])
    expect(meta.rejectReasons.map((reason) => reason.code)).toEqual([
      'WRONG_ISSUE',
      'INSUFFICIENT_EVIDENCE',
      'WRONG_CONTENT',
      'NOT_NEEDED',
      'OTHER',
    ])
  })

  it('응답은 매번 깊은 복사본이다', async () => {
    const { api } = setup()
    const first = await api.getMeta()
    first.apps[0].nameKo = '바뀜'
    const second = await api.getMeta()
    expect(second.apps[0].nameKo).toBe('리블리 아일랜드')
  })

  it('방문자 ID가 UUID가 아니면 400 VISITOR_ID_REQUIRED', async () => {
    const { api } = setup({ getVisitorId: () => 'not-a-uuid' })
    await expectApiError(api.getTimeline(PACKAGE_ID), 400, 'VISITOR_ID_REQUIRED')
  })

  it('없는 앱·이슈·조항은 404', async () => {
    const { api } = setup()
    await expectApiError(api.getTimeline('com.example.none'), 404, 'NOT_FOUND')
    await expectApiError(api.getIssue('ISS-999'), 404, 'NOT_FOUND')
    await expectApiError(api.getClause('bug-report#M-99'), 404, 'NOT_FOUND')
  })

  it('조항은 # 그대로도, %23으로도 찾는다', async () => {
    const { api } = setup()
    const clause = await api.getClause('bug-report#M-01')
    expect(clause).toMatchObject({ number: 'M-01', kind: 'REQUIRED_INFO', title: '기기 정보', synthetic: true })
    expect((await api.getClause('bug-report%23M-01')).id).toBe('bug-report#M-01')
  })
})

describe('타임라인 (SC-1)', () => {
  it('updates 순서와 상태, 3.1.0 아래 ISS-001의 건수', async () => {
    const { api } = setup()
    const timeline = await api.getTimeline(PACKAGE_ID)

    expect(timeline.updates.map((update) => [update.id, update.status])).toEqual([
      ['UPD-livly-3.3.0', 'PLANNED'],
      ['UPD-livly-3.2.0', 'WATCHING'],
      ['UPD-livly-3.1.1', 'WATCHING'],
      ['UPD-livly-3.1.0', 'CLOSED'],
      ['UPD-livly-3.0.0', 'CLOSED'],
    ])
    const planned = timeline.updates[0]
    expect(planned).toMatchObject({
      label: '3.3.0 (예정)',
      synthetic: true,
      baseDateEstimated: false,
      releaseNoteRegistered: false,
      prepCardStatus: null,
    })
    expect(timeline.updates.slice(1).every((u) => u.releaseNoteRegistered === null)).toBe(true)

    const update310 = timeline.updates.find((update) => update.id === UPDATE_310)
    expect(update310?.baseDateEstimated).toBe(true)
    // 긴급도 → 글 수 순. ISS-004는 증가, ISS-005는 변화 없음(업데이트 전부터 있던 문제)
    expect(update310?.issues.map((issue) => issue.id)).toEqual(['ISS-001', 'ISS-004', 'ISS-005'])
    const issue = update310!.issues[0]
    expect(issue).toMatchObject({
      title: '타이틀 복귀 오류',
      typeLabel: 'BUG',
      urgency: 'HIGH',
      status: 'OPEN',
      empty: false,
      hasSynthetic: true,
      channelCounts: { review: 12, inquiry: 2 },
    })
    expect(issue.counts).toEqual([
      {
        market: 'JP',
        before: { related: 0, total: 23, versionUnknown: 0, from: '2026-11-03', to: '2026-11-16' },
        after: { related: 10, total: 28, versionUnknown: 1, from: '2026-11-17', to: '2026-11-30' },
        verdict: 'INCREASE',
        outOfRangeReason: null,
      },
      {
        market: 'KR',
        before: { related: 0, total: 4, versionUnknown: 0, from: '2026-11-03', to: '2026-11-16' },
        after: { related: 0, total: 2, versionUnknown: 0, from: '2026-11-17', to: '2026-11-30' },
        verdict: 'LOW_SAMPLE',
        outOfRangeReason: null,
      },
    ])
  })

  it('다른 이슈, 보류·묶이지 않은 건수, 재생 대기 글', async () => {
    const { api } = setup()
    const timeline = await api.getTimeline(PACKAGE_ID)
    const byUpdate = Object.fromEntries(
      timeline.updates.map((update) => [update.id, update.issues.map((i) => i.id)]),
    )
    expect(byUpdate).toEqual({
      'UPD-livly-3.3.0': [],
      'UPD-livly-3.2.0': [],
      'UPD-livly-3.1.1': ['ISS-006', 'ISS-008', 'ISS-003'],
      'UPD-livly-3.1.0': ['ISS-001', 'ISS-004', 'ISS-005'],
      'UPD-livly-3.0.0': ['ISS-002', 'ISS-007', 'ISS-009'],
    })
    const iss002 = timeline.updates[4].issues[0]
    expect(iss002.counts.map((c) => [c.market, c.before.related, c.before.total, c.after.related, c.after.total, c.verdict])).toEqual([
      ['JP', 1, 20, 5, 25, 'OUT_OF_RANGE'],
      ['KR', 0, 3, 0, 5, 'OUT_OF_RANGE'],
    ])
    // C-6: 3.0.0의 전 기간(10-21~11-03)이 처리 범위(11-03~11-30) 밖. C-7보다 먼저다
    expect(iss002.counts.map((c) => c.outOfRangeReason)).toEqual(['PROCESSING', 'PROCESSING'])
    expect(iss002.channelCounts).toEqual({ review: 6, inquiry: 1 })
    const iss003 = timeline.updates[2].issues.find((issue) => issue.id === 'ISS-003')!
    expect(iss003.counts.map((c) => [c.verdict, c.outOfRangeReason])).toEqual([
      ['OUT_OF_RANGE', 'COLLECTION'],
      ['OUT_OF_RANGE', 'COLLECTION'],
    ])
    expect(iss003).toMatchObject({ urgency: 'NORMAL', hasSynthetic: false, channelCounts: { review: 3, inquiry: 0 } })

    expect(timeline.holdCounts).toEqual({ review: 6, inquiry: 2 })
    expect(timeline.ungroupedHighCounts).toEqual({ review: 4, inquiry: 1 })
    const notGroupedList = await api.getNotGrouped(PACKAGE_ID, { size: 1 })
    expect(timeline.notGroupedCounts.review + timeline.notGroupedCounts.inquiry).toBe(notGroupedList.total)
    expect(timeline.unboundIssues).toEqual([])
    expect(timeline.pendingPosts.map((p) => [p.id, p.channel, p.lang, p.played, p.synthetic])).toEqual([
      ['Q-021', 'INQUIRY', 'ko', false, true],
      ['Q-022', 'INQUIRY', 'ko', false, true],
      ['Q-030', 'INQUIRY', 'ja', false, true],
      ['Q-031', 'INQUIRY', 'ja', false, true],
      ['Q-032', 'INQUIRY', 'ko', false, true],
      ['Q-033', 'INQUIRY', 'ko', false, true],
      ['Q-034', 'INQUIRY', 'ko', false, true],
      ['Q-035', 'INQUIRY', 'ja', false, true],
      ['Q-036', 'INQUIRY', 'ja', false, true],
      ['Q-037', 'INQUIRY', 'ko', false, true],
      ['Q-038', 'INQUIRY', 'ja', false, true],
      ['Q-039', 'INQUIRY', 'ja', false, true],
      ['Q-040', 'INQUIRY', 'ko', false, true],
      ['Q-041', 'INQUIRY', 'ko', false, true],
      ['Q-042', 'INQUIRY', 'ko', false, true],
      ['Q-043', 'INQUIRY', 'ja', false, true],
      ['Q-044', 'INQUIRY', 'ja', false, true],
      ['Q-045', 'INQUIRY', 'ko', false, true],
    ])
    expect(timeline.pendingPosts.every((p) => p.preview.length <= 40)).toBe(true)
    expect(timeline.pendingPosts[0].preview.startsWith('GLL 들어가면 튕겨요')).toBe(true)
    expect(timeline.pendingPosts[0].preview.length).toBeLessThanOrEqual(40)
  })
})

describe('이슈 상세와 글 목록 (SC-3)', () => {
  it('ISS-001의 영향, 빠진 정보 14/12, 초안 참조', async () => {
    const { api } = setup()
    const issue = await api.getIssue('ISS-001')
    expect(issue).toMatchObject({
      origin: 'FIXED',
      status: 'OPEN',
      urgency: 'HIGH',
      summaryStale: false,
      manualStale: false,
      channelCounts: { review: 12, inquiry: 2 },
      preparedBy: null,
      resolution: null,
    })
    expect(issue.impact.baseUpdate).toEqual({
      id: UPDATE_310,
      label: '3.1.0',
      baseDate: '2026-11-17',
      baseDateEstimated: true,
    })
    expect(issue.impact.overlaps).toEqual([
      { id: 'UPD-livly-3.0.0', label: '3.0.0', baseDate: '2026-11-04' },
      { id: 'UPD-livly-3.1.1', label: '3.1.1', baseDate: '2026-11-23' },
      { id: 'UPD-livly-3.2.0', label: '3.2.0', baseDate: '2026-11-26' },
    ])
    expect(issue.impact.relatedChangeItem).toEqual({
      id: 'CHG-livly-3.1.0-01',
      kind: 'EVENT',
      title: 'GLL 무료 체험 이벤트 시작',
      synthetic: true,
    })
    expect(issue.impact.reason).toContain('가능성')
    expect(issue.impact.stale).toBe(false)
    expect(issue.impact.evidenceInsufficient).toBe(false)
    expect(issue.missingInfo[0]).toEqual({
      infoKey: 'DEVICE',
      label: '기기 정보',
      required: 14,
      missing: 12,
      clause: { id: 'bug-report#M-01', number: 'M-01', title: '기기 정보', synthetic: true },
    })
    expect(issue.missingInfo.length).toBeGreaterThan(1)
    expect(issue.affectedVersions).toEqual([
      { version: '3.1.0', count: 5 },
      { version: '3.2.0', count: 3 },
      { version: '3.1.1', count: 3 },
      { version: null, count: 1 },
    ])
    expect(issue.actions.every((action) => /^M-\d{2}$/.test(action.clause.number))).toBe(true)
    expect(issue.drafts).toEqual([
      { id: TICKET_001, kind: 'TICKET', status: 'PENDING' },
      { id: QUESTION_001, kind: 'QUESTION', status: 'PENDING' },
    ])
    expect(issue.countsVersion).toMatch(/^cv-/)
  })

  it('ISS-003은 비교 불가라 근거 부족, 미확인 0건, 티켓 초안만', async () => {
    const { api } = setup()
    const issue = await api.getIssue('ISS-003')
    expect(issue.impact.evidenceInsufficient).toBe(true)
    expect(issue.missingInfo.map((row) => [row.infoKey, row.required, row.missing])).toEqual([
      ['DEVICE', 3, 0],
      ['OS_VERSION', 3, 0],
      ['APP_VERSION', 3, 0],
      ['REPRO_STEPS', 3, 0],
    ])
    expect(issue.drafts.map((draft) => draft.kind)).toEqual(['TICKET'])
  })

  it('missingInfoKey=DEVICE는 미확인 글 12건, 전체 목록 total은 채널 합과 같다', async () => {
    const { api } = setup()
    const missing = await api.getIssuePosts('ISS-001', { missingInfoKey: 'DEVICE' })
    expect(missing.total).toBe(12)
    expect(missing.items.map((post) => post.id)).toEqual([
      'R-00495',
      'R-00488',
      'R-00475',
      'R-00468',
      'R-00460',
      'R-00452',
      'R-00444',
      'R-00437',
      'Q-003',
      'R-00430',
      'R-00421',
      'R-00415',
    ])

    const issue = await api.getIssue('ISS-001')
    const all = await api.getIssuePosts('ISS-001')
    expect(all.total).toBe(issue.channelCounts.review + issue.channelCounts.inquiry)
    expect(all.items[0].id).toBe('R-00495')
    expect(all.items.every((post) => post.issueId === 'ISS-001')).toBe(true)
    const inquiry = all.items.find((post) => post.channel === 'INQUIRY')
    expect(inquiry).toMatchObject({ market: null, rating: null, appVersion: null, synthetic: true, excerptKo: null })
    const review = all.items.find((post) => post.channel === 'REVIEW')
    expect(review?.synthetic).toBe(false)
  })

  it('페이지: size 20 초과는 20, 음수·정수 아님·모르는 쿼리 값은 400', async () => {
    const { api } = setup()
    const page = await api.getIssuePosts('ISS-001', { page: 1, size: 5 })
    expect(page).toMatchObject({ page: 1, size: 5, total: 14 })
    expect(page.items).toHaveLength(5)
    expect((await api.getIssuePosts('ISS-001', { size: 50 })).size).toBe(20)
    await expectApiError(api.getIssuePosts('ISS-001', { size: -1 }), 400, 'INVALID_REQUEST')
    await expectApiError(api.getIssuePosts('ISS-001', { page: 1.5 }), 400, 'INVALID_REQUEST')
    await expectApiError(api.getHolds(PACKAGE_ID, { page: -1 }), 400, 'INVALID_REQUEST')
    await expectApiError(api.getIssuePosts('ISS-001', { missingInfoKey: 'NOPE' }), 400, 'INVALID_REQUEST')
    await expectApiError(
      api.getIssuePosts('ISS-001', { at: 'now' as unknown as 'basis' }),
      400,
      'INVALID_REQUEST',
    )
  })

  it('보류함은 긴급도 → 날짜 순, 200자 넘는 글은 잘린다', async () => {
    const { api } = setup()
    const holds = await api.getHolds(PACKAGE_ID)
    expect(holds.items.map((post) => [post.id, post.urgency])).toEqual([
      ['R-00466', 'HIGH'],
      ['R-00427', 'HIGH'],
      ['R-00402', 'NORMAL'],
      ['R-00334', 'NORMAL'],
      ['Q-012', 'LOW'],
      ['Q-016', 'LOW'],
      ['R-00331', 'LOW'],
      ['R-00471', null],
    ])
    expect(holds.items.every((post) => post.result === 'HOLD' && post.holdReason !== null)).toBe(true)
    const long = holds.items[0]
    expect(long.excerptTruncated).toBe(true)
    expect(long.excerpt).toHaveLength(200)
    expect(holds.items.find((post) => post.id === 'R-00471')?.typeLabel).toBeNull()

    const ungrouped = await api.getUngrouped(PACKAGE_ID)
    expect(ungrouped.total).toBe(5)
    expect(ungrouped.items.every((post) => post.urgency === 'HIGH' && post.result === 'NOT_GROUPED')).toBe(true)
  })
})

describe('초안과 승인 (SC-4)', () => {
  it('티켓을 고쳐 승인하면 기록이 남고 이슈가 티켓 승인됨이 된다', async () => {
    const { api, storage, options } = setup()
    const draft = (await api.getDraft(TICKET_001)) as TicketDraft
    expect(draft.kind).toBe('TICKET')
    expect(draft.status).toBe('PENDING')
    expect(draft.approval).toBeNull()
    expect(Object.keys(draft.editable).sort()).toEqual(['reproHints', 'severity', 'severityReason', 'symptom', 'title'])
    expect(draft.locked.beforeAfter).toHaveLength(2)
    expect(draft.locked.representativePosts.length).toBeLessThanOrEqual(3)
    expect(draft.locked.representativePosts.length).toBeGreaterThan(0)
    expect(draft.locked.baseUpdate?.id).toBe(UPDATE_310)
    expect(draft.locked.baseDateNote).toBe('추정 출시일 기준 비교')
    expect(draft.locked.relatedChangeItem?.title).toBe('GLL 무료 체험 이벤트 시작')
    expect(draft.locked.clauses.length).toBeGreaterThan(0)

    const response = await api.decideDraft(TICKET_001, {
      action: 'APPROVE',
      editable: { title: '고친 제목' },
      countsVersion: draft.countsVersion,
    })
    expect(response.issueStatus).toBe('TICKET_APPROVED')
    expect(response.draft.status).toBe('APPROVED')
    const approval = response.draft.approval!
    expect(approval).toMatchObject({
      action: 'APPROVE',
      edited: true,
      decidedAt: FIXED_NOW.toISOString(),
      recordLabel: '티켓 생성됨',
      channelCountsAtDecision: { review: 12, inquiry: 2 },
      postCountAtDecision: 14,
      postCountNow: 14,
      rejectReasonCode: null,
      rejectReasonText: null,
    })
    expect(approval.body.editable.title).toBe('고친 제목')
    expect(approval.body.editable.symptom).toBe(draft.editable.symptom)
    expect(approval.countsAtDecision).toEqual(draft.locked.beforeAfter)

    await expectApiError(
      api.decideDraft(TICKET_001, { action: 'APPROVE', countsVersion: draft.countsVersion }),
      409,
      'ALREADY_DECIDED',
    )

    // 새로 고침(같은 storage로 새 인스턴스)해도 남는다 (SC-4 ⑤)
    expect(storage.getItem(`${MOCK_STATE_KEY_PREFIX}${VISITOR_ID}`)).not.toBeNull()
    const reloaded = createMockApi(options)
    const again = await reloaded.getDraft(TICKET_001)
    expect(again.status).toBe('APPROVED')
    expect(again.approval?.edited).toBe(true)
    expect((again as TicketDraft).editable.title).toBe('고친 제목')
    expect((await reloaded.getIssue('ISS-001')).status).toBe('TICKET_APPROVED')
    const timeline = await reloaded.getTimeline(PACKAGE_ID)
    expect(timeline.updates[3].issues[0].status).toBe('TICKET_APPROVED')
  })

  it('고치지 않고 승인하면 edited false, 확인 질문은 "기록됨"이고 상태는 그대로', async () => {
    const { api } = setup()
    const draft = await api.getDraft(QUESTION_001)
    expect(draft.kind).toBe('QUESTION')
    if (draft.kind !== 'QUESTION') return
    expect(draft.locked.missingSummary[0]).toEqual({ infoKey: 'DEVICE', label: '기기 정보', required: 14, missing: 12 })
    const response = await api.decideDraft(QUESTION_001, {
      action: 'APPROVE',
      editable: { body: draft.editable.body },
      countsVersion: draft.countsVersion,
    })
    expect(response.draft.approval).toMatchObject({ edited: false, recordLabel: '기록됨' })
    expect(response.issueStatus).toBe('OPEN')
  })

  it('반려는 사유가 필요하고, 반려된 초안은 다시 결정할 수 있다', async () => {
    const { api } = setup()
    const draft = await api.getDraft(TICKET_001)
    const base = { action: 'REJECT' as const, countsVersion: draft.countsVersion }
    await expectApiError(api.decideDraft(TICKET_001, base), 400, 'REJECT_REASON_REQUIRED')
    await expectApiError(
      api.decideDraft(TICKET_001, { ...base, rejectReasonCode: 'OTHER', rejectReasonText: '  ' }),
      400,
      'REJECT_REASON_REQUIRED',
    )
    const rejected = await api.decideDraft(TICKET_001, { ...base, rejectReasonCode: 'WRONG_ISSUE' })
    expect(rejected.draft.status).toBe('REJECTED')
    expect(rejected.draft.approval).toMatchObject({ action: 'REJECT', rejectReasonCode: 'WRONG_ISSUE' })
    expect(rejected.issueStatus).toBe('OPEN')

    const approved = await api.decideDraft(TICKET_001, { action: 'APPROVE', countsVersion: draft.countsVersion })
    expect(approved.draft.status).toBe('APPROVED')
    expect(approved.issueStatus).toBe('TICKET_APPROVED')
  })

  it('고칠 수 없는 칸이나 모르는 키는 400 LOCKED_FIELD', async () => {
    const { api } = setup()
    const draft = await api.getDraft(TICKET_001)
    await expectApiError(
      api.decideDraft(TICKET_001, {
        action: 'APPROVE',
        editable: { beforeAfter: [] } as never,
        countsVersion: draft.countsVersion,
      }),
      400,
      'LOCKED_FIELD',
    )
    await expectApiError(
      api.decideDraft(QUESTION_001, {
        action: 'APPROVE',
        editable: { title: 'x' } as never,
        countsVersion: draft.countsVersion,
      }),
      400,
      'LOCKED_FIELD',
    )
    expect((await api.getDraft(TICKET_001)).status).toBe('PENDING')
  })
})

describe('재생 (SC-2)', () => {
  it('Q-021 재생: 다섯 단계 순서, 반영, 문의 +1, JP 건수 그대로', async () => {
    const { api } = setup()
    const before = await api.getIssue('ISS-001')

    const { play, log } = await playPost(api, 'Q-021')
    expect(play).toEqual({ runId: 'RUN-post-Q-021', alreadyApplied: false })
    expect(log.started).toEqual([
      {
        runId: 'RUN-post-Q-021',
        kind: 'POST',
        replay: true,
        label: '저장된 실행 재생(고정 데이터 기준)',
        steps: ['TYPE', 'CANDIDATES', 'GROUPING', 'ISSUE_UPDATE', 'IMPACT'],
      },
    ])
    expect(log.steps.map((step) => [step.seq, step.step, step.label])).toEqual([
      [1, 'TYPE', '유형 판단'],
      [2, 'CANDIDATES', '후보 검색'],
      [3, 'GROUPING', '묶기 판단'],
      [4, 'ISSUE_UPDATE', '이슈 갱신'],
      [5, 'IMPACT', '영향 판단'],
    ])
    expect(log.steps[1].summary).toBe("후보 이슈 3개 (비슷한 글에서: '타이틀 복귀 오류')")
    expect(log.failed).toEqual([])
    expect(log.disconnected).toBe(0)
    expect(log.completed).toHaveLength(1)
    const completed = log.completed[0] as PostRunCompleted
    expect(completed).toMatchObject({ runId: 'RUN-post-Q-021', applied: true, affectedIssueIds: ['ISS-001'] })
    expect(completed.post).toMatchObject({ id: 'Q-021', result: 'ATTACHED', issueId: 'ISS-001', urgency: 'HIGH', moved: false })
    expect(completed.post?.reason).toBeTruthy()

    const after = await api.getIssue('ISS-001')
    expect(after.channelCounts).toEqual({ review: 12, inquiry: 3 })
    expect(after.impact.counts).toEqual(before.impact.counts)
    expect(after.summary).not.toBe(before.summary)
    expect(after.summaryStale).toBe(false)
    expect(after.impact.stale).toBe(false)
    expect((await api.getIssuePosts('ISS-001')).total).toBe(15)

    const timeline = await api.getTimeline(PACKAGE_ID)
    expect(timeline.pendingPosts.find((p) => p.id === 'Q-021')?.played).toBe(true)

    // 다시 재생하면 과정만 보이고 반영하지 않는다
    const second = await playPost(api, 'Q-021')
    expect(second.play.alreadyApplied).toBe(true)
    expect(second.log.steps).toHaveLength(5)
    expect((second.log.completed[0] as PostRunCompleted).applied).toBe(false)
    expect((await api.getIssue('ISS-001')).channelCounts.inquiry).toBe(3)
  })

  it('Q-022는 ISS-002에 붙는다', async () => {
    const { api } = setup()
    const { log } = await playPost(api, 'Q-022')
    expect((log.completed[0] as PostRunCompleted).affectedIssueIds).toEqual(['ISS-002'])
    expect((await api.getIssue('ISS-002')).channelCounts).toEqual({ review: 6, inquiry: 2 })
    expect((await api.getIssue('ISS-001')).channelCounts.inquiry).toBe(2)
  })

  it('재생 대기 글이 아니면 404', async () => {
    const { api } = setup()
    await expectApiError(api.playPendingPost('R-00412'), 404, 'NOT_FOUND')
    await expectApiError(api.playPendingPost('Q-999'), 404, 'NOT_FOUND')
  })

  it('재생 뒤 옛 countsVersion으로 승인하면 409 COUNTS_CHANGED', async () => {
    const { api } = setup()
    const draft = await api.getDraft(TICKET_001)
    await playPost(api, 'Q-021')
    await expectApiError(
      api.decideDraft(TICKET_001, { action: 'APPROVE', countsVersion: draft.countsVersion }),
      409,
      'COUNTS_CHANGED',
    )
    const fresh = await api.getDraft(TICKET_001)
    expect(fresh.countsVersion).not.toBe(draft.countsVersion)
    const approved = await api.decideDraft(TICKET_001, { action: 'APPROVE', countsVersion: fresh.countsVersion })
    expect(approved.draft.approval?.channelCountsAtDecision).toEqual({ review: 12, inquiry: 3 })
  })

  it('승인 뒤 재생하면 postCountNow만 늘어난다', async () => {
    const { api } = setup()
    const draft = await api.getDraft(TICKET_001)
    await api.decideDraft(TICKET_001, { action: 'APPROVE', countsVersion: draft.countsVersion })
    await playPost(api, 'Q-021')
    const after = await api.getDraft(TICKET_001)
    expect(after.approval).toMatchObject({ postCountAtDecision: 14, postCountNow: 15 })
    expect(after.approval?.channelCountsAtDecision).toEqual({ review: 12, inquiry: 2 })
  })

  it('해제 함수를 부르면 더 이상 핸들러를 부르지 않고 반영하지 않는다', async () => {
    const { api } = setup()
    const { log, stop } = listen(api, 'RUN-post-Q-021')
    await vi.advanceTimersByTimeAsync(STEP_GAP_MS * 2)
    expect(log.started).toHaveLength(1)
    expect(log.steps).toHaveLength(2)
    stop()
    await vi.runAllTimersAsync()
    expect(log.steps).toHaveLength(2)
    expect(log.completed).toEqual([])
    expect(log.failed).toEqual([])
    expect(log.disconnected).toBe(0)
    const timeline = await api.getTimeline(PACKAGE_ID)
    expect(timeline.pendingPosts[0].played).toBe(false)
  })

  it('없는 runId는 즉시 onFailed', async () => {
    const { api } = setup()
    const log = await runToEnd(api, 'RUN-nope')
    expect(log.started).toEqual([])
    expect(log.failed).toHaveLength(1)
    expect(log.failed[0].runId).toBe('RUN-nope')
    expect(log.disconnected).toBe(0)
  })
})

describe('runFault', () => {
  it('DISCONNECT_BEFORE_APPLY: 두 단계 뒤 끊기고 반영하지 않는다. 다음 재생은 정상', async () => {
    const { api } = setup({ runFault: 'DISCONNECT_BEFORE_APPLY' })
    const { log } = await playPost(api, 'Q-021')
    expect(log.steps).toHaveLength(2)
    expect(log.disconnected).toBe(1)
    expect(log.completed).toEqual([])
    expect((await api.getTimeline(PACKAGE_ID)).pendingPosts[0].played).toBe(false)

    const retry = await playPost(api, 'Q-021')
    expect(retry.play.alreadyApplied).toBe(false)
    expect((retry.log.completed[0] as PostRunCompleted).applied).toBe(true)
  })

  it('DISCONNECT_AFTER_APPLY: 모든 단계 뒤 반영하고 종료 이벤트 없이 끊긴다', async () => {
    const { api } = setup({ runFault: 'DISCONNECT_AFTER_APPLY' })
    const { log } = await playPost(api, 'Q-021')
    expect(log.steps).toHaveLength(5)
    expect(log.completed).toEqual([])
    expect(log.disconnected).toBe(1)
    expect((await api.getTimeline(PACKAGE_ID)).pendingPosts[0].played).toBe(true)
    expect((await api.playPendingPost('Q-021')).alreadyApplied).toBe(true)
  })

  it('RUN_FAILED: 두 단계 뒤 onFailed', async () => {
    const { api } = setup({ runFault: 'RUN_FAILED' })
    const { log } = await playPost(api, 'Q-021')
    expect(log.steps).toHaveLength(2)
    expect(log.failed).toEqual([{ runId: 'RUN-post-Q-021', message: RUN_FAILED_TEXT }])
    expect(log.completed).toEqual([])
    expect(log.disconnected).toBe(0)
    expect((await api.getTimeline(PACKAGE_ID)).pendingPosts[0].played).toBe(false)
  })
})

describe('글 옮기기 (4.1, 4.2)', () => {
  it('ISSUE: 다른 이슈로 옮기면 양쪽이 다시 세지고 정정 전 기준이 된다', async () => {
    const { api } = setup()
    const response = await api.movePost('R-00412', { target: 'ISSUE', issueId: 'ISS-002' })
    expect(response).toMatchObject({
      fromIssueId: 'ISS-001',
      toIssueId: 'ISS-002',
      affectedIssueIds: ['ISS-001', 'ISS-002'],
    })
    expect(response.post).toMatchObject({ result: 'ATTACHED', issueId: 'ISS-002', moved: true, holdReason: null })

    const from = await api.getIssue('ISS-001')
    expect(from.channelCounts.review).toBe(11)
    expect(from.impact.counts[0].after.related).toBe(9)
    expect(from).toMatchObject({ summaryStale: true, manualStale: true })
    expect(from.impact.stale).toBe(true)
    expect(from.missingInfo[0]).toMatchObject({ required: 13, missing: 12 })
    const to = await api.getIssue('ISS-002')
    expect(to.channelCounts.review).toBe(7)
    expect(to.summaryStale).toBe(true)
    expect((await api.getDraft(TICKET_001)).narrativeStale).toBe(true)

    await expectApiError(
      api.movePost('R-00412', { target: 'ISSUE', issueId: 'ISS-002' }),
      409,
      'INVALID_MOVE',
    )
    await expectApiError(api.movePost('R-00412', { target: 'OTHER' }), 409, 'INVALID_MOVE')
    await expectApiError(
      api.movePost('R-00412', { target: 'ISSUE', issueId: 'ISS-999' }),
      404,
      'NOT_FOUND',
    )

    // 원래 이슈로 되돌리면 집합이 같아져 stale이 풀린다
    await api.movePost('R-00412', { target: 'ISSUE', issueId: 'ISS-001' })
    const back = await api.getIssue('ISS-001')
    expect(back.summaryStale).toBe(false)
    expect(back.channelCounts.review).toBe(12)
  })

  it('OTHER: 보류 글을 닫으면 묶이지 않은 글로 가고 다시 옮길 수 없다', async () => {
    const { api } = setup()
    const before = await api.getTimeline(PACKAGE_ID)
    const response = await api.movePost('R-00466', { target: 'OTHER' })
    expect(response).toMatchObject({ fromIssueId: null, toIssueId: null, affectedIssueIds: [] })
    expect(response.post).toMatchObject({ result: 'NOT_GROUPED', issueId: null, holdReason: null, moved: true })

    const timeline = await api.getTimeline(PACKAGE_ID)
    expect(timeline.holdCounts).toEqual({ review: 5, inquiry: 2 })
    expect(timeline.ungroupedHighCounts).toEqual({ review: 5, inquiry: 1 })
    const ungrouped = await api.getUngrouped(PACKAGE_ID)
    expect(ungrouped.total).toBe(6)
    expect(ungrouped.items.find((post) => post.id === 'R-00466')?.moved).toBe(true)
    expect(timeline.notGroupedCounts.review).toBe(before.notGroupedCounts.review + 1)
    expect(timeline.notGroupedCounts.inquiry).toBe(before.notGroupedCounts.inquiry)
    const notGroupedList = await api.getNotGrouped(PACKAGE_ID, { size: 1 })
    expect(timeline.notGroupedCounts.review + timeline.notGroupedCounts.inquiry).toBe(notGroupedList.total)
    await expectApiError(api.movePost('R-00466', { target: 'OTHER' }), 404, 'NOT_FOUND')
  })

  it('NEW_ISSUE: 방문자 이슈를 만들고 C-10으로 기준 업데이트를 정한다', async () => {
    const { api } = setup()
    await expectApiError(api.movePost('R-00402', { target: 'NEW_ISSUE', title: '  ' }), 400, 'INVALID_REQUEST')
    await expectApiError(
      api.movePost('R-00402', { target: 'NEW_ISSUE', title: '가'.repeat(61) }),
      400,
      'INVALID_REQUEST',
    )
    const response = await api.movePost('R-00402', { target: 'NEW_ISSUE', title: '새 이슈' })
    expect(response.toIssueId).toMatch(/^ISS-V-[0-9a-f]{4}$/)
    expect(response.affectedIssueIds).toEqual([response.toIssueId])
    const issueId = response.toIssueId!

    const issue = await api.getIssue(issueId)
    expect(issue).toMatchObject({
      origin: 'VISITOR',
      title: '새 이슈',
      summary: null,
      actions: [],
      drafts: [],
      status: 'OPEN',
      urgency: 'NORMAL',
      channelCounts: { review: 1, inquiry: 0 },
    })
    expect(issue.impact.relatedChangeItem).toBeNull()
    expect(issue.impact.baseUpdate?.id).toBe('UPD-livly-3.0.0')

    const timeline = await api.getTimeline(PACKAGE_ID)
    // 보통(7건) → 보통(7건, ID 순) → 보통(1건) → 낮음
    expect(timeline.updates[4].issues.map((i) => i.id)).toEqual(['ISS-002', 'ISS-007', issueId, 'ISS-009'])
    const options = await api.getIssueOptions(PACKAGE_ID)
    expect(options.items.map((item) => item.id)).toEqual([
      'ISS-001',
      'ISS-002',
      'ISS-003',
      'ISS-004',
      'ISS-005',
      'ISS-006',
      'ISS-007',
      'ISS-008',
      'ISS-009',
      issueId,
    ])

    // 글을 모두 빼면 기준 업데이트 없음으로 간다
    await api.movePost('R-00402', { target: 'ISSUE', issueId: 'ISS-003' })
    const emptied = await api.getIssue(issueId)
    expect(emptied).toMatchObject({ empty: true, urgency: null })
    expect(emptied.impact).toMatchObject({ baseUpdate: null, counts: [] })
    const after = await api.getTimeline(PACKAGE_ID)
    expect(after.unboundIssues.map((i) => i.id)).toEqual([issueId])
  })

  it('옮길 수 없는 글은 404', async () => {
    const { api } = setup()
    await expectApiError(api.movePost('R-00501', { target: 'ISSUE', issueId: 'ISS-001' }), 404, 'NOT_FOUND')
    await expectApiError(api.movePost('R-00399', { target: 'ISSUE', issueId: 'ISS-001' }), 404, 'NOT_FOUND')
    await expectApiError(api.movePost('Q-021', { target: 'ISSUE', issueId: 'ISS-002' }), 404, 'NOT_FOUND')
    await expectApiError(api.movePost('R-99999', { target: 'OTHER' }), 404, 'NOT_FOUND')
  })
})

describe('준비 카드 (SC-5)', () => {
  it('등록 전에는 registered false, 결정과 모두 승인은 409 NOT_REGISTERED', async () => {
    const { api } = setup()
    expect(await api.getPrepCard(UPDATE_PLANNED)).toEqual({ registered: false })
    await expectApiError(api.decidePrepCardItem('PCI-001', { action: 'APPROVE' }), 409, 'NOT_REGISTERED')
    await expectApiError(api.approveAllPrepCard('PRC-livly-3.3.0-r1'), 409, 'NOT_REGISTERED')
    await expectApiError(api.registerReleaseNote(UPDATE_310), 400, 'INVALID_REQUEST')

    // 등록 요청만으로는 기록되지 않는다
    const register = await api.registerReleaseNote(UPDATE_PLANNED)
    expect(register).toEqual({
      prepCardId: 'PRC-livly-3.3.0-r1',
      runId: 'RUN-prc-livly-3.3.0',
      alreadyRegistered: false,
    })
    expect(await api.getPrepCard(UPDATE_PLANNED)).toEqual({ registered: false })
  })

  it('재생 뒤 등록되고 세 구역의 값이 계약대로 나온다', async () => {
    const { api } = setup()
    const { log } = await registerAndRun(api, UPDATE_PLANNED)
    expect(log.started[0]).toMatchObject({
      kind: 'PREP_CARD',
      label: '저장된 실행 재생(고정 데이터 기준)',
      steps: ['READ_NOTE', 'FIND_ISSUES', 'PICK_BASIS', 'BUILD_CARD'],
    })
    expect(log.steps.map((step) => step.label)).toEqual(['릴리스 노트 읽기', '지난 이슈 찾기', '근거 고르기', '카드 만들기'])
    expect(log.completed[0] as PrepCardRunCompleted).toEqual({
      runId: 'RUN-prc-livly-3.3.0',
      applied: true,
      prepCardId: 'PRC-livly-3.3.0-r1',
    })

    const card = (await api.getPrepCard(UPDATE_PLANNED)) as RegisteredPrepCard
    expect(card).toMatchObject({
      registered: true,
      id: 'PRC-livly-3.3.0-r1',
      updateLabel: '3.3.0 (예정)',
      status: 'IN_PROGRESS',
      synthetic: true,
    })
    const [first, second] = card.items
    expect(first.changeItem.title).toBe('유료 구역 신규 이벤트')
    expect(first.basisType).toBe('PAST_ISSUE')
    expect(first.observed?.issue).toEqual({ id: 'ISS-001', title: '타이틀 복귀 오류' })
    expect(first.observed?.evidenceLabel).toBe('실제 리뷰 12건')
    expect(first.observed?.baseUpdate?.id).toBe(UPDATE_310)
    expect(first.observed?.counts[0]).toMatchObject({
      market: 'JP',
      before: { related: 0, total: 23 },
      after: { related: 10, total: 28 },
      verdict: 'INCREASE',
    })
    expect(first.observed?.currentCounts).toEqual(first.observed?.counts)
    expect(first.observed?.channelCounts).toEqual({ review: 12, inquiry: 2 })
    expect(first.linkedChange).toMatchObject({ title: 'GLL 무료 체험 이벤트 시작', updateLabel: '3.1.0', synthetic: true })
    expect(Object.values(first.editable).every((value) => value.length > 0)).toBe(true)
    expect(second.changeItem.title).toBe('상점 화면 디자인 변경')
    expect(second).toMatchObject({ basisType: 'NONE', observed: null, linkedChange: null })

    const timeline = await api.getTimeline(PACKAGE_ID)
    expect(timeline.updates[0]).toMatchObject({ releaseNoteRegistered: true, prepCardStatus: 'IN_PROGRESS' })
    expect((await api.registerReleaseNote(UPDATE_PLANNED)).alreadyRegistered).toBe(true)
  })

  it('항목 승인은 "준비됨"·"요청 기록됨", 모두 승인 뒤 READY', async () => {
    const { api } = setup()
    await registerAndRun(api, UPDATE_PLANNED)
    await expectApiError(
      api.decidePrepCardItem('PCI-001', { action: 'APPROVE', editable: { title: 'x' } as never }),
      400,
      'LOCKED_FIELD',
    )
    const decided = await api.decidePrepCardItem('PCI-001', {
      action: 'APPROVE',
      editable: { watchItem: '고친 감시 항목' },
    })
    expect(decided.cardStatus).toBe('IN_PROGRESS')
    expect(decided.item.status).toBe('APPROVED')
    expect(decided.item.approval).toMatchObject({
      action: 'APPROVE',
      edited: true,
      recordLabels: ['준비됨', '요청 기록됨'],
      decidedAt: FIXED_NOW.toISOString(),
    })
    expect(decided.item.editable.watchItem).toBe('고친 감시 항목')
    await expectApiError(api.decidePrepCardItem('PCI-001', { action: 'APPROVE' }), 409, 'ALREADY_DECIDED')

    const card = await api.approveAllPrepCard('PRC-livly-3.3.0-r1')
    expect(card.status).toBe('READY')
    expect(card.items[1].approval).toMatchObject({ edited: false, recordLabels: ['준비됨', '요청 기록됨'] })
    expect((await api.getTimeline(PACKAGE_ID)).updates[0].prepCardStatus).toBe('READY')
  })

  it('모든 항목을 반려하면 REJECTED', async () => {
    const { api } = setup()
    await registerAndRun(api, UPDATE_PLANNED)
    await api.decidePrepCardItem('PCI-001', { action: 'REJECT', rejectReasonCode: 'NOT_NEEDED' })
    const last = await api.decidePrepCardItem('PCI-002', { action: 'REJECT', rejectReasonCode: 'NOT_NEEDED' })
    expect(last.cardStatus).toBe('REJECTED')
  })

  it('Q-021 재생 뒤 현재 가상 문의만 1 늘고 근거 값은 그대로', async () => {
    const { api } = setup()
    await registerAndRun(api, UPDATE_PLANNED)
    await playPost(api, 'Q-021')
    const card = (await api.getPrepCard(UPDATE_PLANNED)) as RegisteredPrepCard
    const observed = card.items[0].observed!
    expect(observed.channelCounts.inquiry).toBe(2)
    expect(observed.currentChannelCounts.inquiry).toBe(observed.channelCounts.inquiry + 1)
    expect(observed.currentCounts).toEqual(observed.counts)
  })
})

describe('snapshot과 되돌리기', () => {
  it('snapshot은 방문자의 재생·옮기기와 무관하게 고정 데이터 기준이다', async () => {
    const { api } = setup()
    const initial = await api.getIssueSnapshot('ISS-001')
    await playPost(api, 'Q-021')
    await api.movePost('R-00412', { target: 'ISSUE', issueId: 'ISS-002' })

    const snapshot = await api.getIssueSnapshot('ISS-001')
    expect(snapshot).toEqual(initial)
    expect(snapshot).toMatchObject({
      channelCounts: { review: 12, inquiry: 2 },
      summaryStale: false,
      manualStale: false,
      drafts: [],
      countsVersion: null,
    })
    const posts = await api.getIssuePosts('ISS-001', { at: 'basis' })
    expect(posts.total).toBe(14)
    expect(posts.items.every((post) => !post.moved && post.issueId === 'ISS-001')).toBe(true)
    const missing = await api.getIssuePosts('ISS-001', { missingInfoKey: 'DEVICE', at: 'basis' })
    expect(missing.total).toBe(12)
  })

  it('resetVisitor 뒤에는 처음 방문한 상태와 같다', async () => {
    const { api } = setup()
    const fresh = setup().api
    const initialTimeline = await fresh.getTimeline(PACKAGE_ID)
    const initialIssue = await fresh.getIssue('ISS-001')

    await playPost(api, 'Q-021')
    await api.movePost('R-00466', { target: 'OTHER' })
    await api.movePost('R-00402', { target: 'NEW_ISSUE', title: '새 이슈' })
    const draft = await api.getDraft(TICKET_001)
    await api.decideDraft(TICKET_001, { action: 'APPROVE', countsVersion: draft.countsVersion })
    await registerAndRun(api, UPDATE_PLANNED)

    await api.resetVisitor()
    expect(await api.getTimeline(PACKAGE_ID)).toEqual(initialTimeline)
    expect(await api.getIssue('ISS-001')).toEqual(initialIssue)
    expect(await api.getPrepCard(UPDATE_PLANNED)).toEqual({ registered: false })
    expect((await api.getDraft(TICKET_001)).status).toBe('PENDING')
  })

  it('방문자마다 상태가 따로다', async () => {
    const storage = createMemoryStorage()
    const first = setup({ storage }).api
    const second = setup({
      storage,
      getVisitorId: () => '11111111-2222-4333-8444-555555555555',
    }).api
    await playPost(first, 'Q-021')
    expect((await first.getIssue('ISS-001')).channelCounts.inquiry).toBe(3)
    expect((await second.getIssue('ISS-001')).channelCounts.inquiry).toBe(2)
  })
})

describe('리뷰 Critical 지적의 회귀 테스트', () => {
  const ISS001_KEEP = ['R-00488', 'R-00495']
  const ISS001_OTHERS = [
    'R-00412',
    'R-00415',
    'R-00421',
    'R-00430',
    'R-00437',
    'R-00444',
    'R-00452',
    'R-00460',
    'R-00468',
    'R-00475',
    'Q-003',
    'Q-007',
  ]

  it('고정 이슈의 기준 업데이트도 현재 소속으로 다시 정한다(C-10, 4.1)', async () => {
    const { api } = setup()
    const before = await api.getDraft(TICKET_001)
    for (const postId of ISS001_OTHERS) {
      await api.movePost(postId, { target: 'ISSUE', issueId: 'ISS-002' })
    }
    const issue = await api.getIssue('ISS-001')
    expect((await api.getIssuePosts('ISS-001')).items.map((post) => post.id).sort()).toEqual(ISS001_KEEP)
    // 12-01, 12-02는 3.1.1(11-23~12-06)과 3.2.0(11-26~12-09)의 후 기간에 2건씩 → 기준일이 이른 3.1.1
    expect(issue.impact.baseUpdate?.id).toBe('UPD-livly-3.1.1')
    expect(issue.impact.counts.map((c) => [c.market, c.verdict, c.outOfRangeReason])).toEqual([
      ['JP', 'OUT_OF_RANGE', 'COLLECTION'],
      ['KR', 'OUT_OF_RANGE', 'COLLECTION'],
    ])
    expect(issue.impact.counts[0].after).toMatchObject({ related: 2, from: '2026-11-23', to: '2026-12-06' })

    const timeline = await api.getTimeline(PACKAGE_ID)
    const placed = Object.fromEntries(
      timeline.updates.map((update) => [update.id, update.issues.map((i) => i.id)]),
    )
    expect(placed['UPD-livly-3.1.1']).toContain('ISS-001')
    expect(placed[UPDATE_310]).not.toContain('ISS-001')

    const ticket = (await api.getDraft(TICKET_001)) as TicketDraft
    expect(ticket.locked.baseUpdate?.id).toBe('UPD-livly-3.1.1')
    expect(ticket.locked.beforeAfter).toEqual(issue.impact.counts)
    expect(ticket.countsVersion).not.toBe(before.countsVersion)
  })

  it('ISS-003의 기준 업데이트는 C-10 ① 동률 규칙대로 3.1.1이다', async () => {
    const { api } = setup()
    const issue = await api.getIssue('ISS-003')
    expect(issue.impact.baseUpdate?.id).toBe('UPD-livly-3.1.1')
    const ticket = (await api.getDraft('DRF-ISS-003-TICKET')) as TicketDraft
    expect(ticket.locked.baseUpdate?.id).toBe('UPD-livly-3.1.1')
  })

  it('3.0.0은 전 기간이 처리 범위 밖이라 비교 불가(처리 범위 밖), ISS-002는 근거 부족', async () => {
    const { api } = setup()
    const issue = await api.getIssue('ISS-002')
    expect(issue.impact.baseUpdate?.id).toBe('UPD-livly-3.0.0')
    expect(issue.impact.counts.map((c) => [c.market, c.before.from, c.verdict, c.outOfRangeReason])).toEqual([
      ['JP', '2026-10-21', 'OUT_OF_RANGE', 'PROCESSING'],
      ['KR', '2026-10-21', 'OUT_OF_RANGE', 'PROCESSING'],
    ])
    expect(issue.impact.evidenceInsufficient).toBe(true)
    // 3.1.0(전 11-03~11-16, 후 11-17~11-30)은 처리 범위 안이다(D-27)
    const iss001 = await api.getIssue('ISS-001')
    expect(iss001.impact.counts.map((c) => c.outOfRangeReason)).toEqual([null, null])
  })

  it('빠진 정보 대상은 조항의 대상 채널로 정한다(3.3 ②·④)', async () => {
    const { api } = setup()
    const issue = await api.getIssue('ISS-001')
    const total = issue.channelCounts.review + issue.channelCounts.inquiry
    // 대상: REVIEW, INQUIRY → 모든 키에서 n은 묶인 글 수와 같다
    expect(issue.missingInfo.map((row) => [row.infoKey, row.required])).toEqual([
      ['DEVICE', total],
      ['OS_VERSION', total],
      ['APP_VERSION', total],
      ['REPRO_STEPS', total],
    ])
    // APP_VERSION: 버전 칸이 있는 REVIEW 11건은 행이 없어도 확인됨. 미확인은 버전 칸 없는 리뷰와 MISSING 문의
    expect(issue.missingInfo.find((row) => row.infoKey === 'APP_VERSION')?.missing).toBe(2)
    const appVersionMissing = await api.getIssuePosts('ISS-001', { missingInfoKey: 'APP_VERSION' })
    expect(appVersionMissing.items.map((post) => post.id)).toEqual(['R-00437', 'Q-003'])

    // 확인 행이 없는 보류 글을 넣어도 n에 들어간다(4.2 마지막 문단)
    await api.movePost('R-00402', { target: 'ISSUE', issueId: 'ISS-001' })
    const moved = await api.getIssue('ISS-001')
    expect(moved.missingInfo.find((row) => row.infoKey === 'DEVICE')).toMatchObject({
      required: total + 1,
      missing: 13,
    })
  })

  it('티켓 대표 글은 현재 소속에서 고른다(4.2)', async () => {
    const { api } = setup()
    await api.movePost('R-00412', { target: 'ISSUE', issueId: 'ISS-002' })
    const ticket = (await api.getDraft(TICKET_001)) as TicketDraft
    const ids = ticket.locked.representativePosts.map((post) => post.id)
    expect(ids).not.toContain('R-00412')
    expect(ids.length).toBeGreaterThan(0)
    expect(ticket.locked.representativePosts.every((post) => post.issueId === 'ISS-001')).toBe(true)
    const members = (await api.getIssuePosts('ISS-001')).items.map((post) => post.id)
    expect(ids.every((id) => members.includes(id))).toBe(true)
    // 후 기간(11-17~11-30)의 리뷰만
    expect(
      ticket.locked.representativePosts.every(
        (post) => post.channel === 'REVIEW' && post.postedOn >= '2026-11-17' && post.postedOn <= '2026-11-30',
      ),
    ).toBe(true)
  })
})

describe('고정 데이터 불변식', () => {
  const clauseIds = new Set(CLAUSES.map((clause) => clause.id))
  const issueIds = new Set(ISSUES.map((issue) => issue.id))
  const draftById = new Map(DRAFTS.map((draft) => [draft.id, draft]))

  it('글 ID는 겹치지 않고 R-NNNNN / Q-NNN 형식이다', () => {
    const ids = POSTS.map((post) => post.id)
    expect(new Set(ids).size).toBe(ids.length)
    for (const post of POSTS) {
      expect(post.id).toMatch(post.channel === 'REVIEW' ? /^R-\d{5}$/ : /^Q-\d{3}$/)
    }
  })

  it('REVIEW는 synthetic false이고 마켓이 있다. INQUIRY는 synthetic true이고 마켓·별점·버전이 없다', () => {
    for (const post of POSTS) {
      if (post.channel === 'REVIEW') {
        expect(post.synthetic, post.id).toBe(false)
        expect(post.market, post.id).not.toBeNull()
        expect(post.lang, post.id).toBe(post.market === 'JP' ? 'ja' : 'ko')
      } else {
        expect(post.synthetic, post.id).toBe(true)
        expect([post.market, post.rating, post.appVersion], post.id).toEqual([null, null, null])
      }
    }
  })

  it('날짜는 수집 범위 안이고, 앱 버전은 그 날짜에 나와 있던 버전이다', () => {
    const releaseDateOf = new Map(UPDATES.map((update) => [update.label, update.baseDate]))
    for (const post of POSTS) {
      if (post.seedRole === 'PENDING') {
        expect(post.postedOn, post.id).toBe(DEMO_DATE)
        continue
      }
      expect(isWithin(post.postedOn, '2026-10-21', COLLECTION_END), post.id).toBe(true)
      const released = post.appVersion ? releaseDateOf.get(post.appVersion) : undefined
      if (released) expect(released <= post.postedOn, post.id).toBe(true)
    }
  })

  it('같은 마켓·기간의 고정 REVIEW 수는 분모(total)를 넘지 않는다', () => {
    for (const window of MARKET_WINDOWS) {
      for (const period of [window.before, window.after]) {
        const reviews = POSTS.filter(
          (post) =>
            post.channel === 'REVIEW' &&
            post.market === window.market &&
            isWithin(post.postedOn, period.from, period.to),
        )
        expect(reviews.length, `${window.updateId} ${window.market} ${period.from}~${period.to}`).toBeLessThanOrEqual(period.total)
      }
    }
  })

  it('글이 가리키는 이슈, 이슈가 가리키는 초안, 초안·준비 카드가 가리키는 조항이 모두 있다', () => {
    for (const post of POSTS) {
      if (post.issueId !== null) expect(issueIds.has(post.issueId), post.id).toBe(true)
      expect(post.result === 'ATTACHED' || post.result === 'NEW_ISSUE', post.id).toBe(post.issueId !== null)
      if (post.result === 'HOLD') expect(post.holdReason, post.id).not.toBeNull()
    }
    for (const issue of ISSUES) {
      expect(draftById.get(issue.ticketDraftId)).toMatchObject({ kind: 'TICKET', issueId: issue.id })
      if (issue.questionDraftId !== null) {
        expect(draftById.get(issue.questionDraftId)).toMatchObject({ kind: 'QUESTION', issueId: issue.id })
      }
      for (const action of issue.actions) {
        expect(clauseIds.has(action.clause.id), `${issue.id} ${action.clause.id}`).toBe(true)
        expect(action.clause.number).toMatch(/^M-\d{2}$/)
      }
    }
    for (const draft of DRAFTS) {
      expect(issueIds.has(draft.issueId), draft.id).toBe(true)
      for (const id of draft.clauseIds) expect(clauseIds.has(id), `${draft.id} ${id}`).toBe(true)
    }
    for (const card of PREP_CARDS) {
      for (const item of card.items) {
        for (const id of item.clauseIds) expect(clauseIds.has(id), `${item.id} ${id}`).toBe(true)
        if (item.observedIssueId !== null) expect(issueIds.has(item.observedIssueId)).toBe(true)
      }
    }
  })

  it('같은 변경 항목 ID는 어디서나 같은 제목이다', () => {
    const titles = new Map<string, string>()
    const changes = [
      ...ISSUES.flatMap((issue) => (issue.relatedChangeItem ? [issue.relatedChangeItem] : [])),
      ...PREP_CARDS.flatMap((card) => card.items.flatMap((item) => (item.linkedChange ? [item.linkedChange] : []))),
    ]
    for (const change of changes) {
      expect(titles.get(change.id) ?? change.title, change.id).toBe(change.title)
      titles.set(change.id, change.title)
    }
  })

  it('이슈 제목은 다른 이슈 제목을 품지 않는다(화면이 제목 글자로 이슈를 찾는다)', () => {
    for (const issue of ISSUES) {
      for (const other of ISSUES) {
        if (other.id !== issue.id) expect(issue.title.includes(other.title), `${issue.id} ⊃ ${other.id}`).toBe(false)
      }
    }
  })

  it('모든 고정 이슈는 글이 있고 기준 업데이트가 정해지며, 초안을 열 수 있다. 확인 질문 초안은 미확인이 있을 때만', async () => {
    const { api } = setup()
    const timeline = await api.getTimeline(PACKAGE_ID)
    expect(timeline.unboundIssues).toEqual([])
    for (const fixed of ISSUES) {
      const issue = await api.getIssue(fixed.id)
      expect(issue.empty, fixed.id).toBe(false)
      expect(issue.impact.baseUpdate, fixed.id).not.toBeNull()
      const ticket = (await api.getDraft(fixed.ticketDraftId)) as TicketDraft
      expect(ticket.locked.representativePosts.length, fixed.id).toBeGreaterThan(0)
      const anyMissing = issue.missingInfo.some((row) => row.missing > 0)
      expect(fixed.questionDraftId !== null, fixed.id).toBe(anyMissing)
      if (fixed.questionDraftId) expect((await api.getDraft(fixed.questionDraftId)).kind).toBe('QUESTION')
    }
  })

  it('새 이슈의 영향 판정: ISS-004 증가, ISS-005 변화 없음, 3.1.1·3.0.0 아래는 비교 불가', async () => {
    const { api } = setup()
    const verdicts = async (issueId: string) =>
      (await api.getIssue(issueId)).impact.counts.map((count) => [count.market, count.verdict, count.outOfRangeReason])
    expect(await verdicts('ISS-004')).toEqual([
      ['JP', 'INCREASE', null],
      ['KR', 'LOW_SAMPLE', null],
    ])
    expect(await verdicts('ISS-005')).toEqual([
      ['JP', 'NO_CHANGE', null],
      ['KR', 'LOW_SAMPLE', null],
    ])
    for (const issueId of ['ISS-006', 'ISS-008']) {
      expect((await api.getIssue(issueId)).impact.baseUpdate?.id, issueId).toBe('UPD-livly-3.1.1')
      expect(await verdicts(issueId)).toEqual([
        ['JP', 'OUT_OF_RANGE', 'COLLECTION'],
        ['KR', 'OUT_OF_RANGE', 'COLLECTION'],
      ])
    }
    for (const issueId of ['ISS-007', 'ISS-009']) {
      expect((await api.getIssue(issueId)).impact.baseUpdate?.id, issueId).toBe('UPD-livly-3.0.0')
    }
    expect((await api.getIssue('ISS-006')).urgency).toBe('HIGH')
    expect((await api.getIssue('ISS-009')).urgency).toBe('LOW')
  })
})

describe('묶지 않은 글 전부', () => {
  const notGroupedFixtures = POSTS.filter(
    (post) => post.seedRole === 'INITIAL' && post.result === 'NOT_GROUPED',
  )

  it('긴급도와 상관없이 NOT_GROUPED 글 전부를 긴급도 → 날짜 늦은 순 → ID 순으로 준다', async () => {
    const { api } = setup()
    const first = await api.getNotGrouped(PACKAGE_ID)
    expect(first.total).toBe(notGroupedFixtures.length)
    expect(first.total).toBe(29)
    expect([first.page, first.size, first.items.length]).toEqual([0, 20, 20])
    expect(first.items.slice(0, 10).map((post) => [post.id, post.urgency])).toEqual([
      ['R-00496', 'HIGH'],
      ['Q-014', 'HIGH'],
      ['R-00455', 'HIGH'],
      ['R-00399', 'HIGH'],
      ['R-00328', 'HIGH'],
      ['Q-010', 'NORMAL'],
      ['Q-027', 'NORMAL'],
      ['Q-023', 'NORMAL'],
      ['R-00512', 'NORMAL'],
      ['R-00508', 'NORMAL'],
    ])
    expect(first.items.every((post) => post.result === 'NOT_GROUPED' && post.issueId === null)).toBe(true)
    // 긴급 높음 목록은 이 목록의 앞머리와 같다
    const ungrouped = await api.getUngrouped(PACKAGE_ID)
    expect(first.items.slice(0, ungrouped.total).map((post) => post.id)).toEqual(
      ungrouped.items.map((post) => post.id),
    )
  })

  it('쪽 나누기는 다른 목록과 같고, 두 쪽을 이으면 전체가 한 번씩 나온다', async () => {
    const { api } = setup()
    const first = await api.getNotGrouped(PACKAGE_ID, { page: 0 })
    const second = await api.getNotGrouped(PACKAGE_ID, { page: 1 })
    expect(second.items).toHaveLength(9)
    const ids = [...first.items, ...second.items].map((post) => post.id)
    expect(new Set(ids).size).toBe(29)
    expect(new Set(ids)).toEqual(new Set(notGroupedFixtures.map((post) => post.id)))
    const small = await api.getNotGrouped(PACKAGE_ID, { page: 2, size: 5 })
    expect(small.items.map((post) => post.id)).toEqual(ids.slice(10, 15))
    expect((await api.getNotGrouped(PACKAGE_ID, { page: 9 })).items).toEqual([])
    await expectApiError(api.getNotGrouped(PACKAGE_ID, { page: -1 }), 400, 'INVALID_REQUEST')
    await expectApiError(api.getNotGrouped('no.such.app'), 404, 'NOT_FOUND')
  })

  it('처리하지 않은 글(UNPROCESSED), 재생 대기 글, 보류·이슈 글은 들어가지 않는다', async () => {
    const { api } = setup()
    const all = await api.getNotGrouped(PACKAGE_ID, { size: 20 })
    const rest = await api.getNotGrouped(PACKAGE_ID, { page: 1, size: 20 })
    const ids = new Set([...all.items, ...rest.items].map((post) => post.id))
    expect(ids.has('R-00501')).toBe(false)
    for (const post of POSTS) {
      if (post.seedRole === 'PENDING' || post.result !== 'NOT_GROUPED') {
        expect(ids.has(post.id), post.id).toBe(false)
      }
    }
  })

  it("보류함에서 '그 외로 닫기' 한 글은 긴급도가 낮아도 이 목록에 moved로 들어온다", async () => {
    const { api } = setup()
    const response = await api.movePost('R-00331', { target: 'OTHER' })
    expect(response.post.urgency).toBe('LOW')
    const all = [
      ...(await api.getNotGrouped(PACKAGE_ID)).items,
      ...(await api.getNotGrouped(PACKAGE_ID, { page: 1 })).items,
    ]
    expect(all).toHaveLength(30)
    expect(all.find((post) => post.id === 'R-00331')).toMatchObject({
      result: 'NOT_GROUPED',
      issueId: null,
      moved: true,
    })
    // 긴급 높음 목록과 건수는 그대로다
    expect((await api.getUngrouped(PACKAGE_ID)).total).toBe(5)
    expect((await api.getTimeline(PACKAGE_ID)).ungroupedHighCounts).toEqual({ review: 4, inquiry: 1 })
  })

  it('방문자마다 따로다: 한 방문자가 닫은 글은 다른 방문자 목록에 없다', async () => {
    const storage = createMemoryStorage()
    const first = setup({ storage }).api
    const second = setup({
      storage,
      getVisitorId: () => '11111111-2222-4333-8444-555555555555',
    }).api
    await first.movePost('R-00471', { target: 'OTHER' })
    expect((await first.getNotGrouped(PACKAGE_ID)).total).toBe(30)
    expect((await second.getNotGrouped(PACKAGE_ID)).total).toBe(29)
    await first.resetVisitor()
    expect((await first.getNotGrouped(PACKAGE_ID)).total).toBe(29)
  })
})

describe('고정 데이터 불변식: 일반 글(NOT_GROUPED)', () => {
  // 버그가 아닌 일반 글로 더한 글. 긴급 높음 건수를 바꾸지 않게 HIGH를 두지 않는다
  const GENERAL_IDS = [
    ...Array.from({ length: 15 }, (_, i) => `R-${String(502 + i).padStart(5, '0')}`),
    ...Array.from({ length: 7 }, (_, i) => `Q-${String(23 + i).padStart(3, '0')}`),
  ]

  it('NOT_GROUPED 글은 이슈가 없고 보류 이유가 없으며 유형이 있다', () => {
    for (const post of POSTS.filter((p) => p.result === 'NOT_GROUPED')) {
      expect(post.issueId, post.id).toBeNull()
      expect(post.holdReason, post.id).toBeNull()
      expect(post.typeLabel, post.id).not.toBeNull()
      expect(post.urgency, post.id).not.toBeNull()
    }
  })

  it('더한 일반 글은 모두 있고, HIGH가 없고, 이유가 한국어 한 문장이며, 버그 유형·증상이 없다', () => {
    const byId = new Map(POSTS.map((post) => [post.id, post]))
    for (const id of GENERAL_IDS) {
      const post = byId.get(id)
      expect(post, id).toBeDefined()
      if (!post) continue
      expect(post.seedRole, id).toBe('INITIAL')
      expect(post.result, id).toBe('NOT_GROUPED')
      expect(post.urgency, id).not.toBe('HIGH')
      expect(['LOW', 'NORMAL'], id).toContain(post.urgency)
      expect(['OTHER', 'REPORT'], id).toContain(post.typeLabel)
      expect(post.symptomKo, id).toBeNull()
      for (const text of [post.reason, post.urgencyReason]) {
        expect(text, id).toMatch(/[가-힣]/)
        expect(text, id).toMatch(/다\.$/)
        expect(text, id).not.toContain('—')
      }
      if (post.channel === 'REVIEW') {
        expect(post.rating, id).not.toBeNull()
      }
    }
    // 이유 문장은 글마다 조금씩 다르다
    const reasons = GENERAL_IDS.map((id) => byId.get(id)?.reason)
    expect(new Set(reasons).size).toBeGreaterThan(GENERAL_IDS.length / 2)
  })

  it('일반 글은 리뷰와 문의, 일본어와 한국어가 섞여 있고 일본어 리뷰가 가장 많다', () => {
    const posts = POSTS.filter((post) => GENERAL_IDS.includes(post.id))
    const count = (pred: (post: (typeof posts)[number]) => boolean) => posts.filter(pred).length
    const jaReviews = count((p) => p.channel === 'REVIEW' && p.lang === 'ja')
    expect(jaReviews).toBeGreaterThan(count((p) => p.channel === 'REVIEW' && p.lang === 'ko'))
    expect(jaReviews).toBeGreaterThan(count((p) => p.channel === 'INQUIRY'))
    expect(count((p) => p.channel === 'INQUIRY' && p.lang === 'ja')).toBeGreaterThan(0)
    expect(count((p) => p.channel === 'INQUIRY' && p.lang === 'ko')).toBeGreaterThan(0)
    expect(count((p) => p.typeLabel === 'REPORT')).toBeGreaterThan(0)
  })
})

describe('수집함의 대기 글 (가짜 응답 데이터)', () => {
  const pendingPosts = POSTS.filter((post) => post.seedRole === 'PENDING')
  const replayByPostId = new Map(PENDING_REPLAYS.map((replay) => [replay.postId, replay]))
  const issueById = new Map(ISSUES.map((issue) => [issue.id, issue]))
  const STEP_CODES = ['TYPE', 'CANDIDATES', 'GROUPING', 'ISSUE_UPDATE', 'IMPACT']
  const attached = pendingPosts.filter((post) => post.result === 'ATTACHED')
  const holds = pendingPosts.filter((post) => post.result === 'HOLD')
  const notGrouped = pendingPosts.filter((post) => post.result === 'NOT_GROUPED')

  /** 결과마다 몇 단계에서 끝나는지 (기능명세서 3.1: 1·3단계에서 끝나면 남은 단계는 SKIPPED) */
  function doneStepsOf(post: (typeof pendingPosts)[number]): number {
    if (post.result === 'NOT_GROUPED') return 1
    if (post.result === 'HOLD') return post.holdReason === 'SYMPTOM_UNKNOWN' ? 1 : 3
    return 5
  }

  it('대기 글은 14건 이상이고 Q-021, Q-022가 맨 앞이며 결과가 섞여 있다', () => {
    expect(pendingPosts.length).toBeGreaterThanOrEqual(14)
    expect(pendingPosts.slice(0, 2).map((post) => post.id)).toEqual(['Q-021', 'Q-022'])
    expect(attached.length).toBeGreaterThanOrEqual(5)
    expect(holds.some((post) => post.holdReason === 'SYMPTOM_UNKNOWN')).toBe(true)
    expect(holds.some((post) => post.holdReason === 'STAGE_UNKNOWN')).toBe(true)
    expect(notGrouped.length).toBeGreaterThanOrEqual(3)
    expect(new Set(pendingPosts.map((post) => post.lang))).toEqual(new Set(['ko', 'ja']))
  })

  it('모든 대기 글에 저장된 과정이 하나씩 있고, 과정은 대기 글만 가리킨다', () => {
    expect(PENDING_REPLAYS.map((replay) => replay.postId)).toEqual(pendingPosts.map((post) => post.id))
    for (const replay of PENDING_REPLAYS) {
      expect(replay.runId, replay.postId).toBe(`RUN-post-${replay.postId}`)
    }
    expect(new Set(PENDING_REPLAYS.map((replay) => replay.runId)).size).toBe(PENDING_REPLAYS.length)
  })

  it('다섯 단계 형식: 순서와 이름, 끝난 단계까지 DONE이고 나머지는 SKIPPED', () => {
    for (const post of pendingPosts) {
      const steps = replayByPostId.get(post.id)?.steps ?? []
      expect(steps.map((step) => [step.seq, step.step]), post.id).toEqual(STEP_CODES.map((code, i) => [i + 1, code]))
      const done = doneStepsOf(post)
      steps.forEach((step, index) => {
        expect(step.status, `${post.id} ${step.step}`).toBe(index < done ? 'DONE' : 'SKIPPED')
        if (index < done) expect(step.summary.trim().length, `${post.id} ${step.step}`).toBeGreaterThan(0)
        expect(step.summary, post.id).not.toContain('—')
      })
      // 1단계 줄 끝에 긴급도가 붙는다(기능명세서 3.1)
      expect(steps[0].summary, post.id).toMatch(/ · 긴급 (높음|보통|낮음)$/)
    }
  })

  it('붙는 글은 실제 이슈를 가리키고, 이슈마다 대기 글이 하나뿐이며, 재생 뒤 요약은 원래 요약에 이어 쓴다', () => {
    for (const post of attached) {
      const issue = issueById.get(post.issueId ?? '')
      expect(issue, post.id).toBeDefined()
      const replay = replayByPostId.get(post.id)
      expect(replay?.summaryAfter.startsWith(issue?.summary ?? '-'), post.id).toBe(true)
      expect(replay?.summaryAfter.includes(post.id), post.id).toBe(true)
      expect(replay?.steps[2].summary, post.id).toBe(`'${issue?.title}'에 붙임`)
    }
    const issueIds = attached.map((post) => post.issueId)
    expect(new Set(issueIds).size).toBe(issueIds.length)
  })

  it('이슈 갱신 줄의 "가상 문의 n건 → n+1건"은 처음 상태의 건수와 맞다', async () => {
    const { api } = setup()
    for (const post of attached) {
      const issue = await api.getIssue(post.issueId ?? '')
      const n = issue.channelCounts.inquiry
      expect(replayByPostId.get(post.id)?.steps[3].summary, post.id).toBe(`가상 문의 ${n}건 → ${n + 1}건`)
    }
  })

  it('모두 넣으면 붙은 이슈의 문의만 1씩 늘고, 보류함·묶지 않은 글 목록에 들어간다. 리뷰 전후 건수는 그대로', async () => {
    const { api } = setup()
    const before = await api.getTimeline(PACKAGE_ID)
    const issuesBefore = new Map<string, Awaited<ReturnType<ApiClient['getIssue']>>>()
    for (const issue of ISSUES) issuesBefore.set(issue.id, await api.getIssue(issue.id))

    for (const post of pendingPosts) {
      const { play, log } = await playPost(api, post.id)
      expect(play.alreadyApplied, post.id).toBe(false)
      expect(log.steps.map((step) => step.status), post.id).toEqual(
        replayByPostId.get(post.id)?.steps.map((step) => step.status),
      )
      const completed = log.completed[0] as PostRunCompleted
      expect(completed.applied, post.id).toBe(true)
      expect(completed.post, post.id).toMatchObject({
        id: post.id,
        result: post.result,
        holdReason: post.holdReason,
        issueId: post.issueId,
      })
      expect(completed.affectedIssueIds, post.id).toEqual(post.issueId ? [post.issueId] : [])
    }

    const after = await api.getTimeline(PACKAGE_ID)
    expect(after.pendingPosts.every((post) => post.played)).toBe(true)
    const countChannel = (posts: typeof pendingPosts, channel: 'REVIEW' | 'INQUIRY') =>
      posts.filter((post) => post.channel === channel).length
    expect(after.holdCounts).toEqual({
      review: before.holdCounts.review + countChannel(holds, 'REVIEW'),
      inquiry: before.holdCounts.inquiry + countChannel(holds, 'INQUIRY'),
    })
    const highNotGrouped = notGrouped.filter((post) => post.urgency === 'HIGH')
    expect(highNotGrouped.length).toBeGreaterThan(0)
    expect(after.ungroupedHighCounts).toEqual({
      review: before.ungroupedHighCounts.review + countChannel(highNotGrouped, 'REVIEW'),
      inquiry: before.ungroupedHighCounts.inquiry + countChannel(highNotGrouped, 'INQUIRY'),
    })

    for (const issue of ISSUES) {
      const was = issuesBefore.get(issue.id)!
      const now = await api.getIssue(issue.id)
      const added = pendingPosts.filter((post) => post.issueId === issue.id)
      expect(now.channelCounts, issue.id).toEqual({
        review: was.channelCounts.review + countChannel(added, 'REVIEW'),
        inquiry: was.channelCounts.inquiry + countChannel(added, 'INQUIRY'),
      })
      // 붙은 글은 모두 가상 문의라 리뷰 전후 건수와 판정은 그대로다
      expect(now.impact.counts, issue.id).toEqual(was.impact.counts)
      if (added.length > 0) {
        expect(now.summary, issue.id).toBe(replayByPostId.get(added[added.length - 1].id)?.summaryAfter)
      } else {
        expect(now.summary, issue.id).toBe(was.summary)
      }
    }

    /** 쪽마다 20건까지라 쪽을 이어 붙여 전부 모은다 */
    async function allIds(load: (page: number) => Promise<{ items: { id: string }[]; total: number }>) {
      const ids: string[] = []
      for (let page = 0; ; page += 1) {
        const result = await load(page)
        ids.push(...result.items.map((post) => post.id))
        if (result.items.length === 0 || ids.length >= result.total) return ids
      }
    }
    const holdIds = await allIds((page) => api.getHolds(PACKAGE_ID, { page }))
    for (const post of holds) expect(holdIds, post.id).toContain(post.id)
    const ungroupedIds = await allIds((page) => api.getUngrouped(PACKAGE_ID, { page }))
    for (const post of highNotGrouped) expect(ungroupedIds, post.id).toContain(post.id)
    const notGroupedIds = await allIds((page) => api.getNotGrouped!(PACKAGE_ID, { page }))
    for (const post of notGrouped) expect(notGroupedIds, post.id).toContain(post.id)
  })

  it('보류로 가는 대기 글을 넣으면 보류함 건수가 그 채널만 1 는다', async () => {
    const { api } = setup()
    const before = await api.getTimeline(PACKAGE_ID)
    const target = holds[0]
    await playPost(api, target.id)
    const after = await api.getTimeline(PACKAGE_ID)
    expect(after.holdCounts.inquiry).toBe(before.holdCounts.inquiry + 1)
    expect(after.holdCounts.review).toBe(before.holdCounts.review)
    expect(after.ungroupedHighCounts).toEqual(before.ungroupedHighCounts)
  })
})
