// 가짜 서버. 방문자 상태를 storage에 JSON으로 두고, 요청 때마다 기능명세서 4장대로 다시 센다.
// 메서드는 모두 동기이고, 지연·깊은 복사·재생 타이머는 mockApi.ts가 맡는다.
// 화면 코드는 숫자를 다시 세지 않는다. 숫자는 여기서만 센다.

import { ApiError } from '../client'
import type {
  AffectedVersions,
  BaseUpdate,
  ChannelCounts,
  Count,
  CountPeriod,
  DecisionAction,
  DecisionRequest,
  DecisionResponse,
  Draft,
  DraftApproval,
  DraftRef,
  DraftStatus,
  ErrorCode,
  HoldReason,
  Impact,
  IssueDetail,
  IssueOptions,
  IssueOrigin,
  IssuePostsQuery,
  IssueStatus,
  ManualClause,
  Market,
  Meta,
  MissingInfo,
  MoveRequest,
  MoveResponse,
  OutOfRangeReason,
  OverlapUpdate,
  PlayResponse,
  Post,
  PostPage,
  PostResult,
  PrepCard,
  PrepCardItem,
  PrepCardItemApproval,
  PrepCardItemDecisionRequest,
  PrepCardItemDecisionResponse,
  PrepCardStatus,
  RegisteredPrepCard,
  RegisterReleaseNoteResponse,
  RunCompleted,
  RunKind,
  StepCompleted,
  Timeline,
  TimelineIssue,
  TimelineUpdate,
  UpdateStatus,
  Urgency,
} from '../types'
import { isValidVisitorId } from '../visitor'
import { addDays, isWithin } from './dates'
import {
  APP_MARKETS,
  CLAUSES,
  COLLECTION_END,
  COLLECTION_START,
  DEMO_DATE,
  DRAFTS,
  EDITABLE_KEYS,
  ISSUES,
  MARKET_WINDOWS,
  META,
  PENDING_REPLAYS,
  POSTS,
  PREP_CARD_EDITABLE_KEYS,
  PREP_CARDS,
  PREP_RUN_STEPS,
  PROCESSED_FROM,
  PROCESSED_TO,
  REQUIRED_INFO,
  UPDATES,
  WINDOW_DAYS,
  type FixtureDraft,
  type FixtureIssue,
  type FixturePost,
  type FixturePrepCard,
  type FixturePrepItem,
  type FixtureUpdate,
  type InfoKey,
} from './fixtures'

/* ------------------------------------------------------------------ */
/* 상수                                                                 */
/* ------------------------------------------------------------------ */

export const MOCK_STATE_KEY_PREFIX = 'ops-assistant.mock.state.'
const STATE_VERSION = 1

/** C-8 증가·감소의 최소 관련 리뷰 수 */
export const INCREASE_MIN_COUNT = 3
/** C-8 증가·감소의 최소 비율 차(%p) */
export const INCREASE_MIN_RATE_POINT = 10
/** C-7 판단 보류의 분모 하한 */
export const LOW_SAMPLE_MIN_TOTAL = 10

const DEFAULT_PAGE_SIZE = 20
const MAX_PAGE_SIZE = 20
const NEW_ISSUE_TITLE_MAX = 60
const VISITOR_ISSUE_PREFIX = 'ISS-V-'
const VISITOR_ISSUE_SUFFIX_LENGTH = 4
const PREVIEW_LENGTH = 40
const EXCERPT_LENGTH = 200
const REPRESENTATIVE_POST_MAX = 3
const BASIS_AT = 'basis'
const APP_VERSION_KEY: InfoKey = 'APP_VERSION'
const OTHER_REJECT_CODE = 'OTHER'

export const RUN_FAILED_MESSAGE = '재생이 끊겼습니다. 다시 눌러 주세요.'

const RECORD_LABEL_TICKET = '티켓 생성됨'
const RECORD_LABEL_QUESTION = '기록됨'
const RECORD_LABEL_REJECTED = '반려됨'
const PREP_ITEM_APPROVE_LABELS = ['준비됨', '요청 기록됨']
const PREP_ITEM_REJECT_LABELS = [RECORD_LABEL_REJECTED]
const EVIDENCE_SYNTHETIC_ONLY = '가상 글만'

const URGENCY_RANK: Record<Urgency, number> = { HIGH: 3, NORMAL: 2, LOW: 1 }
const NO_URGENCY_RANK = 0

const ERROR_MESSAGES: Record<ErrorCode, string> = {
  VISITOR_ID_REQUIRED: '방문자 정보를 확인하지 못했습니다. 새로 고침해 주세요.',
  INVALID_REQUEST: '요청 형식이 올바르지 않습니다.',
  LOCKED_FIELD: '고칠 수 없는 칸이 들어 있습니다.',
  REJECT_REASON_REQUIRED: '반려 사유를 골라 주세요.',
  NOT_FOUND: '찾을 수 없습니다.',
  COUNTS_CHANGED: '건수가 바뀌었습니다. 다시 확인해 주세요.',
  ALREADY_DECIDED: '이미 승인된 항목입니다.',
  NOT_REGISTERED: '릴리스 노트 등록이 아직 기록되지 않았습니다.',
  NOT_RESOLVED: '해결 확인 전에는 결정할 수 없습니다.',
  INVALID_MOVE: '이 글은 그곳으로 옮길 수 없습니다.',
  INTERNAL_ERROR: '서버 오류가 났습니다. 다시 시도해 주세요.',
}
const REJECT_TEXT_REQUIRED_MESSAGE = '기타 사유를 적어 주세요.'

const HTTP_STATUS: Record<ErrorCode, number> = {
  VISITOR_ID_REQUIRED: 400,
  INVALID_REQUEST: 400,
  LOCKED_FIELD: 400,
  REJECT_REASON_REQUIRED: 400,
  NOT_FOUND: 404,
  COUNTS_CHANGED: 409,
  ALREADY_DECIDED: 409,
  NOT_REGISTERED: 409,
  NOT_RESOLVED: 409,
  INVALID_MOVE: 409,
  INTERNAL_ERROR: 500,
}

function fail(code: ErrorCode, message?: string): never {
  throw new ApiError(HTTP_STATUS[code], code, message ?? ERROR_MESSAGES[code])
}

/* ------------------------------------------------------------------ */
/* 방문자 상태                                                           */
/* ------------------------------------------------------------------ */

interface MoveRecord {
  postId: string
  target: 'ISSUE' | 'OTHER'
  issueId: string | null
  at: string
}

interface VisitorIssueRecord {
  id: string
  packageId: string
  title: string
  createdAt: string
}

interface DraftDecisionRecord {
  /** 원본과 다른 고친 칸(누적) */
  edits: Record<string, unknown>
  approval: Omit<DraftApproval, 'postCountNow'>
}

interface PrepItemDecisionRecord {
  edits: Record<string, unknown>
  approval: PrepCardItemApproval
}

interface VisitorState {
  version: number
  playedPostIds: string[]
  moves: MoveRecord[]
  visitorIssues: VisitorIssueRecord[]
  registrations: { updateId: string; at: string }[]
  draftDecisions: Record<string, DraftDecisionRecord>
  prepItemDecisions: Record<string, PrepItemDecisionRecord>
}

function emptyState(): VisitorState {
  return {
    version: STATE_VERSION,
    playedPostIds: [],
    moves: [],
    visitorIssues: [],
    registrations: [],
    draftDecisions: {},
    prepItemDecisions: {},
  }
}

/* ------------------------------------------------------------------ */
/* 조회용 표                                                             */
/* ------------------------------------------------------------------ */

const POST_BY_ID = new Map(POSTS.map((post) => [post.id, post]))
const UPDATE_BY_ID = new Map(UPDATES.map((update) => [update.id, update]))
const CLAUSE_BY_ID = new Map(CLAUSES.map((clause) => [clause.id, clause]))
const DRAFT_BY_ID = new Map(DRAFTS.map((draft) => [draft.id, draft]))
const FIXED_ISSUE_BY_ID = new Map(ISSUES.map((issue) => [issue.id, issue]))
const REPLAY_BY_POST_ID = new Map(PENDING_REPLAYS.map((r) => [r.postId, r]))
const REPLAY_BY_RUN_ID = new Map(PENDING_REPLAYS.map((r) => [r.runId, r]))
const PREP_CARD_BY_RUN_ID = new Map(PREP_CARDS.map((c) => [c.runId, c]))
const PREP_CARD_BY_ID = new Map(PREP_CARDS.map((c) => [c.id, c]))
const PREP_CARD_BY_UPDATE_ID = new Map(PREP_CARDS.map((c) => [c.updateId, c]))
const KNOWN_PACKAGE_IDS = new Set(META.apps.map((app) => app.packageId))
const INFO_KEYS = new Set<string>(REQUIRED_INFO.map((info) => info.infoKey))
const TARGET_CHANNELS_BY_KEY = new Map(
  REQUIRED_INFO.map((info) => [info.infoKey, info.targetChannels]),
)
const APP_BY_PACKAGE_ID = new Map(META.apps.map((app) => [app.packageId, app]))
const REJECT_CODES = new Set(META.rejectReasons.map((reason) => reason.code))

function windowOf(updateId: string, market: string) {
  return MARKET_WINDOWS.find(
    (window) => window.updateId === updateId && window.market === market,
  )
}

function clauseRef(clauseId: string) {
  const clause = CLAUSE_BY_ID.get(clauseId)
  if (!clause) throw new Error(`없는 조항: ${clauseId}`)
  return {
    id: clause.id,
    number: clause.number,
    title: clause.title,
    synthetic: clause.synthetic,
  }
}

function updateStatus(update: FixtureUpdate): UpdateStatus {
  if (update.baseDate === null) return 'DATE_UNKNOWN'
  if (update.baseDate > DEMO_DATE) return 'PLANNED'
  if (DEMO_DATE <= addDays(update.baseDate, WINDOW_DAYS - 1)) return 'WATCHING'
  return 'CLOSED'
}

function isReleased(update: FixtureUpdate): boolean {
  const status = updateStatus(update)
  return status === 'WATCHING' || status === 'CLOSED'
}

function toBaseUpdate(update: FixtureUpdate): BaseUpdate {
  return {
    id: update.id,
    label: update.label,
    baseDate: update.baseDate ?? '',
    baseDateEstimated: update.baseDateEstimated,
  }
}

function compareText(a: string, b: string): number {
  if (a < b) return -1
  if (a > b) return 1
  return 0
}

function urgencyRank(urgency: Urgency | null): number {
  return urgency === null ? NO_URGENCY_RANK : URGENCY_RANK[urgency]
}

/* ------------------------------------------------------------------ */
/* 소속 (4.1)                                                            */
/* ------------------------------------------------------------------ */

interface PostState {
  fixture: FixturePost
  result: PostResult
  holdReason: HoldReason | null
  issueId: string | null
  moved: boolean
}

type Membership = Map<string, PostState>

function initialPostState(post: FixturePost): PostState {
  return {
    fixture: post,
    result: post.result,
    holdReason: post.holdReason,
    issueId: post.issueId,
    moved: false,
  }
}

/** 고정 소속 → (재생 반영) → (옮긴 기록 시간순, 마지막 기록이 이김) */
function buildMembership(
  state: VisitorState,
  options: { replay: boolean; moves: boolean },
): Membership {
  const membership: Membership = new Map()
  for (const post of POSTS) {
    if (post.seedRole === 'INITIAL') {
      membership.set(post.id, initialPostState(post))
    }
  }
  if (options.replay) {
    for (const postId of state.playedPostIds) {
      const post = POST_BY_ID.get(postId)
      if (post && post.seedRole === 'PENDING') {
        membership.set(post.id, initialPostState(post))
      }
    }
  }
  if (options.moves) {
    for (const move of state.moves) {
      const current = membership.get(move.postId)
      if (!current) continue
      membership.set(move.postId, {
        ...current,
        result: move.target === 'OTHER' ? 'NOT_GROUPED' : 'ATTACHED',
        holdReason: null,
        issueId: move.target === 'OTHER' ? null : move.issueId,
        moved: true,
      })
    }
  }
  return membership
}

function currentMembership(state: VisitorState): Membership {
  return buildMembership(state, { replay: true, moves: true })
}

function basisMembership(state: VisitorState): Membership {
  return buildMembership(state, { replay: false, moves: false })
}

function toPost(postState: PostState): Post {
  const post = postState.fixture
  return {
    id: post.id,
    channel: post.channel,
    market: post.market,
    lang: post.lang,
    postedOn: post.postedOn,
    rating: post.rating,
    appVersion: post.appVersion,
    excerpt: post.body.slice(0, EXCERPT_LENGTH),
    excerptTruncated: post.body.length > EXCERPT_LENGTH,
    excerptKo: null,
    summary: post.summary,
    synthetic: post.synthetic,
    result: postState.result,
    holdReason: postState.holdReason,
    typeLabel: post.typeLabel,
    symptomKo: post.symptomKo,
    stage: post.stage,
    reason: post.reason,
    urgency: post.urgency,
    urgencyReason: post.urgencyReason,
    issueId: postState.issueId,
    moved: postState.moved,
  }
}

/** 날짜 늦은 순 → 글 ID 오름차순 (1.3 묶인 글) */
function byDateDescThenId(a: PostState, b: PostState): number {
  return (
    compareText(b.fixture.postedOn, a.fixture.postedOn) ||
    compareText(a.fixture.id, b.fixture.id)
  )
}

/** 긴급도 순위 → 날짜 늦은 순 → 글 ID (보류함·묶이지 않은 글) */
function byUrgencyThenDate(a: PostState, b: PostState): number {
  return (
    urgencyRank(b.fixture.urgency) - urgencyRank(a.fixture.urgency) ||
    byDateDescThenId(a, b)
  )
}

/* ------------------------------------------------------------------ */
/* 이슈 계산                                                             */
/* ------------------------------------------------------------------ */

interface IssueDef {
  id: string
  packageId: string
  title: string
  origin: IssueOrigin
  fixed: FixtureIssue | null
}

function issueDefs(state: VisitorState): IssueDef[] {
  const fixed: IssueDef[] = ISSUES.map((issue) => ({
    id: issue.id,
    packageId: issue.packageId,
    title: issue.title,
    origin: 'FIXED',
    fixed: issue,
  }))
  const visitor: IssueDef[] = state.visitorIssues.map((issue) => ({
    id: issue.id,
    packageId: issue.packageId,
    title: issue.title,
    origin: 'VISITOR',
    fixed: null,
  }))
  return [...fixed, ...visitor]
}

function membersOf(membership: Membership, issueId: string): PostState[] {
  return [...membership.values()]
    .filter((post) => post.issueId === issueId)
    .sort(byDateDescThenId)
}

function countPeriod(
  reviews: PostState[],
  market: string,
  from: string,
  to: string,
  total: number,
): CountPeriod {
  const related = reviews.filter(
    (post) =>
      post.fixture.market === market &&
      isWithin(post.fixture.postedOn, from, to),
  )
  return {
    related: related.length,
    total,
    versionUnknown: related.filter((post) => post.fixture.appVersion === null)
      .length,
    from,
    to,
  }
}

/** C-6 → C-7 → C-8. 비율 차는 나눗셈 없이 정수로 비교한다(4.1) */
function judge(
  before: CountPeriod,
  after: CountPeriod,
): Count['verdict'] {
  if (before.total < LOW_SAMPLE_MIN_TOTAL || after.total < LOW_SAMPLE_MIN_TOTAL) {
    return 'LOW_SAMPLE'
  }
  const threshold = INCREASE_MIN_RATE_POINT * before.total * after.total
  const increase =
    (after.related * before.total - before.related * after.total) * 100
  if (after.related >= INCREASE_MIN_COUNT && increase >= threshold) {
    return 'INCREASE'
  }
  const decrease =
    (before.related * after.total - after.related * before.total) * 100
  if (before.related >= INCREASE_MIN_COUNT && decrease >= threshold) {
    return 'DECREASE'
  }
  return 'NO_CHANGE'
}

/**
 * C-6: 전·후 기간의 하루라도 수집 범위 밖이면 COLLECTION, 그렇지 않고 처리 범위 밖의 날이 있으면 PROCESSING.
 * 처리하지 않는 앱(processed = false)은 모든 날이 처리 범위 밖이다(기능명세서 6.2)
 */
function outOfRangeReasonOf(
  packageId: string,
  market: Market,
  from: string,
  to: string,
): OutOfRangeReason | null {
  if (from < COLLECTION_START[market] || to > COLLECTION_END) return 'COLLECTION'
  if (APP_BY_PACKAGE_ID.get(packageId)?.processed !== true) return 'PROCESSING'
  if (from < PROCESSED_FROM || to > PROCESSED_TO) return 'PROCESSING'
  return null
}

/** 마켓마다 한 줄(JP, KR). 분자는 묶인 REVIEW로, 분모와 기간은 고정 표로 */
function countsFor(updateId: string, members: PostState[]): Count[] {
  const update = UPDATE_BY_ID.get(updateId)
  if (!update) return []
  const reviews = members.filter((post) => post.fixture.channel === 'REVIEW')
  const counts: Count[] = []
  for (const market of APP_MARKETS) {
    const window = windowOf(updateId, market)
    if (!window) continue
    const before = countPeriod(
      reviews,
      market,
      window.before.from,
      window.before.to,
      window.before.total,
    )
    const after = countPeriod(
      reviews,
      market,
      window.after.from,
      window.after.to,
      window.after.total,
    )
    const outOfRange = outOfRangeReasonOf(
      update.packageId,
      market,
      window.before.from,
      window.after.to,
    )
    counts.push({
      market,
      before,
      after,
      verdict: outOfRange ? 'OUT_OF_RANGE' : judge(before, after),
      outOfRangeReason: outOfRange,
    })
  }
  return counts
}

/** C-9: 전·후 기간 안에 기준일이 있는 같은 앱의 다른 업데이트 */
function overlapsFor(updateId: string): OverlapUpdate[] {
  const window = windowOf(updateId, APP_MARKETS[0])
  const self = UPDATE_BY_ID.get(updateId)
  if (!window || !self) return []
  return UPDATES.filter(
    (update) =>
      update.id !== updateId &&
      update.packageId === self.packageId &&
      isReleased(update) &&
      update.baseDate !== null &&
      isWithin(update.baseDate, window.before.from, window.after.to),
  )
    .sort((a, b) => compareText(a.baseDate ?? '', b.baseDate ?? ''))
    .map((update) => ({
      id: update.id,
      label: update.label,
      baseDate: update.baseDate ?? '',
    }))
}

/** 버전 업데이트 우선 → 업데이트 ID 순 (기능명세서 3.1 아래 C-10 동률) */
function byKindThenId(a: FixtureUpdate, b: FixtureUpdate): number {
  const kindRank = (update: FixtureUpdate) => (update.kind === 'VERSION' ? 0 : 1)
  return kindRank(a) - kindRank(b) || compareText(a.id, b.id)
}

/** C-10 ①②③. 고정 이슈와 방문자가 만든 이슈 모두 소속으로 요청 때마다 다시 정한다(기능명세서 4.1) */
function chooseBaseUpdate(
  packageId: string,
  members: PostState[],
): string | null {
  if (members.length === 0) return null
  const candidates = UPDATES.filter(
    (update) =>
      update.packageId === packageId &&
      isReleased(update) &&
      update.baseDate !== null,
  )
  const reviews = members.filter((post) => post.fixture.channel === 'REVIEW')
  // ① 후 기간에 든 관련 리뷰(모든 마켓 합)가 가장 많은 업데이트
  const scored = candidates
    .map((update) => {
      const from = update.baseDate ?? ''
      const to = addDays(from, WINDOW_DAYS - 1)
      const inAfter = reviews.filter((post) =>
        isWithin(post.fixture.postedOn, from, to),
      ).length
      return { update, inAfter }
    })
    .filter((entry) => entry.inAfter >= 1)
    .sort(
      (a, b) =>
        b.inAfter - a.inAfter ||
        compareText(a.update.baseDate ?? '', b.update.baseDate ?? '') ||
        byKindThenId(a.update, b.update),
    )
  if (scored.length > 0) return scored[0].update.id
  // ② 가장 이른 글 날짜와 같거나 앞선 기준일 중 가장 가까운 업데이트
  const earliest = members
    .map((post) => post.fixture.postedOn)
    .sort(compareText)[0]
  const before = candidates
    .filter((update) => (update.baseDate ?? '') <= earliest)
    .sort(
      (a, b) =>
        compareText(b.baseDate ?? '', a.baseDate ?? '') || byKindThenId(a, b),
    )
  return before.length > 0 ? before[0].id : null
}

function channelCountsOf(members: PostState[]): ChannelCounts {
  return {
    review: members.filter((post) => post.fixture.channel === 'REVIEW').length,
    inquiry: members.filter((post) => post.fixture.channel === 'INQUIRY')
      .length,
  }
}

/** C-3 영향 버전: 묶인 REVIEW 전체. 건수 많은 순 → 버전 내림차순, 버전 미상은 맨 끝 */
function affectedVersionsOf(members: PostState[]): AffectedVersions {
  const byVersion = new Map<string | null, number>()
  for (const post of members) {
    if (post.fixture.channel !== 'REVIEW') continue
    const version = post.fixture.appVersion
    byVersion.set(version, (byVersion.get(version) ?? 0) + 1)
  }
  return [...byVersion.entries()]
    .map(([version, count]) => ({ version, count }))
    .sort((a, b) => {
      if (a.version === null) return 1
      if (b.version === null) return -1
      return b.count - a.count || compareText(b.version, a.version)
    })
}

/** 3.3 4번의 확인됨 조건 */
function isConfirmed(post: FixturePost, infoKey: InfoKey): boolean {
  if (
    infoKey === APP_VERSION_KEY &&
    post.channel === 'REVIEW' &&
    post.appVersion !== null
  ) {
    return true
  }
  return post.infoChecks[infoKey] === 'CONFIRMED'
}

/** 3.3 ②: 조항의 targetChannels에 글의 채널이 있으면 대상. 확인 행이 있는지와 관계없다 */
function isTarget(post: FixturePost, infoKey: InfoKey): boolean {
  return TARGET_CHANNELS_BY_KEY.get(infoKey)?.includes(post.channel) ?? false
}

/** 키마다 n(대상 글 수)과 m(확인됨이 아닌 글 수). 대상 글이 없는 키는 줄을 만들지 않는다 */
function missingInfoOf(members: PostState[]): MissingInfo[] {
  const rows: MissingInfo[] = []
  for (const { infoKey, clauseId } of REQUIRED_INFO) {
    const targets = members.filter((post) => isTarget(post.fixture, infoKey))
    if (targets.length === 0) continue
    const clause = clauseRef(clauseId)
    rows.push({
      infoKey,
      label: clause.title,
      required: targets.length,
      missing: targets.filter((post) => !isConfirmed(post.fixture, infoKey))
        .length,
      clause,
    })
  }
  return rows
}

function maxUrgency(members: PostState[]): Urgency | null {
  let best: Urgency | null = null
  for (const post of members) {
    if (urgencyRank(post.fixture.urgency) > urgencyRank(best)) {
      best = post.fixture.urgency
    }
  }
  return best
}

/** 간단한 문자열 해시(FNV-1a 32비트) */
function hashText(text: string): string {
  let hash = 0x811c9dc5
  for (let index = 0; index < text.length; index += 1) {
    hash ^= text.charCodeAt(index)
    hash = Math.imul(hash, 0x01000193)
  }
  return (hash >>> 0).toString(16).padStart(8, '0')
}

/** 4.3: 기준 업데이트, 마켓별 기간·분자·분모·판정, 채널별 건수, 영향 버전, 키별 n·m */
function countsVersionOf(
  baseUpdateId: string | null,
  counts: Count[],
  channelCounts: ChannelCounts,
  affectedVersions: AffectedVersions,
  missingInfo: MissingInfo[],
): string {
  const period = (p: CountPeriod) =>
    [p.from, p.to, p.related, p.total, p.versionUnknown].join(',')
  const text = [
    `base:${baseUpdateId ?? '-'}`,
    ...counts.map(
      (count) =>
        `${count.market}:${period(count.before)}/${period(count.after)}/${count.verdict}`,
    ),
    `channel:${channelCounts.review},${channelCounts.inquiry}`,
    `versions:${affectedVersions.map((v) => `${v.version ?? '-'}=${v.count}`).join(';')}`,
    `missing:${missingInfo.map((m) => `${m.infoKey}=${m.required}/${m.missing}`).join(';')}`,
  ].join('|')
  return `cv-${hashText(text)}`
}

type Mode = 'current' | 'basis'

/** 이슈 하나의 계산 결과. 상세·타임라인·초안이 함께 쓴다 */
interface IssueCalc {
  def: IssueDef
  members: PostState[]
  baseUpdateId: string | null
  counts: Count[]
  channelCounts: ChannelCounts
  affectedVersions: AffectedVersions
  missingInfo: MissingInfo[]
  urgency: Urgency | null
  stale: boolean
  countsVersion: string
}

function sameMembers(a: PostState[], b: PostState[]): boolean {
  if (a.length !== b.length) return false
  const ids = new Set(a.map((post) => post.fixture.id))
  return b.every((post) => ids.has(post.fixture.id))
}

function calcIssue(
  def: IssueDef,
  state: VisitorState,
  mode: Mode,
  membership: Membership,
): IssueCalc {
  const members = membersOf(membership, def.id)
  // 4.1: 기준 업데이트도 이 소속으로 다시 센다(C-10). 글이 0건이면 null
  const baseUpdateId = chooseBaseUpdate(def.packageId, members)

  const counts = baseUpdateId ? countsFor(baseUpdateId, members) : []
  const channelCounts = channelCountsOf(members)
  const affectedVersions = affectedVersionsOf(members)
  const missingInfo = missingInfoOf(members)

  // 4.2: (고정 소속 + 재생 반영)과 현재 소속이 다르면 정정 전 기준. 방문자가 만든 이슈는 해석이 없어 표시하지 않는다
  let stale = false
  if (mode === 'current' && def.fixed) {
    const reference = membersOf(
      buildMembership(state, { replay: true, moves: false }),
      def.id,
    )
    stale = !sameMembers(reference, members)
  }

  return {
    def,
    members,
    baseUpdateId,
    counts,
    channelCounts,
    affectedVersions,
    missingInfo,
    urgency: maxUrgency(members),
    stale,
    countsVersion: countsVersionOf(
      baseUpdateId,
      counts,
      channelCounts,
      affectedVersions,
      missingInfo,
    ),
  }
}

/** 타임라인의 이슈 순서: 긴급도 순위 → 글 수 많은 순 → 이슈 ID 순 (1.2) */
function byIssueOrder(a: IssueCalc, b: IssueCalc): number {
  const size = (calc: IssueCalc) =>
    calc.channelCounts.review + calc.channelCounts.inquiry
  return (
    urgencyRank(b.urgency) - urgencyRank(a.urgency) ||
    size(b) - size(a) ||
    compareText(a.def.id, b.def.id)
  )
}

function draftStatusOf(state: VisitorState, draftId: string): DraftStatus {
  const record = state.draftDecisions[draftId]
  if (!record) return 'PENDING'
  return record.approval.action === 'APPROVE' ? 'APPROVED' : 'REJECTED'
}

/** 2.3: 티켓 승인 → TICKET_APPROVED, 그 밖 OPEN (해결 확인은 2순위라 없음) */
function issueStatusOf(state: VisitorState, def: IssueDef): IssueStatus {
  if (!def.fixed) return 'OPEN'
  return draftStatusOf(state, def.fixed.ticketDraftId) === 'APPROVED'
    ? 'TICKET_APPROVED'
    : 'OPEN'
}

/** 재생으로 글이 붙으면 요약은 재생본의 요약으로 바뀐다(4.2). 마지막에 재생한 글이 이긴다 */
function summaryOf(state: VisitorState, issue: FixtureIssue, mode: Mode): string {
  if (mode === 'basis') return issue.summary
  let summary = issue.summary
  for (const postId of state.playedPostIds) {
    const post = POST_BY_ID.get(postId)
    const replay = REPLAY_BY_POST_ID.get(postId)
    if (post && replay && post.issueId === issue.id) {
      summary = replay.summaryAfter
    }
  }
  return summary
}

function impactOf(calc: IssueCalc): Impact {
  const base = calc.baseUpdateId ? UPDATE_BY_ID.get(calc.baseUpdateId) : null
  return {
    baseUpdate: base ? toBaseUpdate(base) : null,
    counts: calc.counts,
    overlaps: calc.baseUpdateId ? overlapsFor(calc.baseUpdateId) : [],
    relatedChangeItem: calc.def.fixed?.relatedChangeItem ?? null,
    reason: calc.def.fixed?.reason ?? '',
    evidenceInsufficient: calc.counts.every(
      (count) =>
        count.verdict === 'LOW_SAMPLE' || count.verdict === 'OUT_OF_RANGE',
    ),
    stale: calc.stale,
  }
}

function draftRefsOf(state: VisitorState, issue: FixtureIssue): DraftRef[] {
  const ids = [issue.ticketDraftId, issue.questionDraftId].filter(
    (id): id is string => id !== null,
  )
  return ids.map((id) => {
    const draft = DRAFT_BY_ID.get(id)
    if (!draft) throw new Error(`없는 초안: ${id}`)
    return { id, kind: draft.kind, status: draftStatusOf(state, id) }
  })
}

/* ------------------------------------------------------------------ */
/* 요청 검사                                                             */
/* ------------------------------------------------------------------ */

function parsePage(query?: { page?: number; size?: number }) {
  const page = query?.page ?? 0
  const size = query?.size ?? DEFAULT_PAGE_SIZE
  if (typeof page !== 'number' || !Number.isInteger(page) || page < 0) {
    fail('INVALID_REQUEST')
  }
  if (typeof size !== 'number' || !Number.isInteger(size) || size < 1) {
    fail('INVALID_REQUEST')
  }
  return { page, size: Math.min(size, MAX_PAGE_SIZE) }
}

function paginate(
  posts: PostState[],
  query: { page?: number; size?: number } | undefined,
  toItem: (post: PostState) => Post = toPost,
): PostPage {
  const { page, size } = parsePage(query)
  const start = page * size
  return {
    items: posts.slice(start, start + size).map(toItem),
    page,
    size,
    total: posts.length,
  }
}

function isPlainObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function isStringArray(value: unknown): value is string[] {
  return Array.isArray(value) && value.every((item) => typeof item === 'string')
}

/** editable에는 고칠 수 있는 칸만. 모르는 키·고칠 수 없는 칸이면 LOCKED_FIELD (1.4) */
function readEdits(
  editable: unknown,
  allowedKeys: readonly string[],
  isValidValue: (key: string, value: unknown) => boolean,
): Record<string, unknown> {
  if (editable === undefined || editable === null) return {}
  if (!isPlainObject(editable)) fail('INVALID_REQUEST')
  for (const [key, value] of Object.entries(editable)) {
    if (!allowedKeys.includes(key)) fail('LOCKED_FIELD')
    if (!isValidValue(key, value)) fail('INVALID_REQUEST')
  }
  return { ...editable }
}

function readAction(action: unknown): DecisionAction {
  if (action !== 'APPROVE' && action !== 'REJECT') fail('INVALID_REQUEST')
  return action
}

function readRejectReason(
  action: DecisionAction,
  code: unknown,
  text: unknown,
): { code: string | null; text: string | null } {
  if (action !== 'REJECT') return { code: null, text: null }
  if (typeof code !== 'string' || code.trim() === '') {
    fail('REJECT_REASON_REQUIRED')
  }
  if (!REJECT_CODES.has(code)) fail('INVALID_REQUEST')
  const trimmed = typeof text === 'string' ? text.trim() : ''
  if (code === OTHER_REJECT_CODE && trimmed === '') {
    fail('REJECT_REASON_REQUIRED', REJECT_TEXT_REQUIRED_MESSAGE)
  }
  return { code, text: trimmed === '' ? null : trimmed }
}

function sameValue(a: unknown, b: unknown): boolean {
  return JSON.stringify(a) === JSON.stringify(b)
}

/** 원본과 다른 칸만 남긴다 */
function diffFromOriginal(
  original: Record<string, unknown>,
  merged: Record<string, unknown>,
): Record<string, unknown> {
  const diff: Record<string, unknown> = {}
  for (const [key, value] of Object.entries(merged)) {
    if (!sameValue(original[key], value)) diff[key] = value
  }
  return diff
}

function prepCardStatusOf(card: FixturePrepCard, state: VisitorState): PrepCardStatus {
  const statuses = card.items.map((item) => prepItemStatusOf(state, item))
  if (statuses.every((status) => status === 'REJECTED')) return 'REJECTED'
  if (
    statuses.every((status) => status !== 'PENDING') &&
    statuses.some((status) => status === 'APPROVED')
  ) {
    return 'READY'
  }
  return 'IN_PROGRESS'
}

function prepItemStatusOf(
  state: VisitorState,
  item: FixturePrepItem,
): DraftStatus {
  const record = state.prepItemDecisions[item.id]
  if (!record) return 'PENDING'
  return record.approval.action === 'APPROVE' ? 'APPROVED' : 'REJECTED'
}

/* ------------------------------------------------------------------ */
/* 가짜 서버                                                             */
/* ------------------------------------------------------------------ */

export interface MockServerOptions {
  storage: Storage
  now: () => Date
  getVisitorId: () => string
}

export interface RunScript {
  kind: RunKind
  steps: StepCompleted[]
}

interface Session {
  visitorId: string
  state: VisitorState
}

export class MockServer {
  private readonly storage: Storage
  private readonly now: () => Date
  private readonly readVisitorId: () => string

  constructor(options: MockServerOptions) {
    this.storage = options.storage
    this.now = options.now
    this.readVisitorId = options.getVisitorId
  }

  /* ---------------- 상태 저장 ---------------- */

  private stateKey(visitorId: string): string {
    return `${MOCK_STATE_KEY_PREFIX}${visitorId}`
  }

  private visitorId(): string {
    const visitorId = this.readVisitorId()
    if (!isValidVisitorId(visitorId)) fail('VISITOR_ID_REQUIRED')
    return visitorId
  }

  private session(): Session {
    const visitorId = this.visitorId()
    const raw = this.storage.getItem(this.stateKey(visitorId))
    if (raw === null) return { visitorId, state: emptyState() }
    try {
      const parsed = JSON.parse(raw) as VisitorState
      if (parsed.version !== STATE_VERSION) {
        return { visitorId, state: emptyState() }
      }
      return { visitorId, state: { ...emptyState(), ...parsed } }
    } catch {
      return { visitorId, state: emptyState() }
    }
  }

  private save(session: Session): void {
    this.storage.setItem(
      this.stateKey(session.visitorId),
      JSON.stringify(session.state),
    )
  }

  private nowIso(): string {
    return this.now().toISOString()
  }

  private requireApp(packageId: string): void {
    if (!KNOWN_PACKAGE_IDS.has(packageId)) fail('NOT_FOUND')
  }

  private findIssueDef(state: VisitorState, issueId: string): IssueDef {
    const def = issueDefs(state).find((issue) => issue.id === issueId)
    if (!def) fail('NOT_FOUND')
    return def
  }

  /* ---------------- 1.1 기본 정보 ---------------- */

  getMeta(): Meta {
    this.visitorId()
    return META
  }

  resetVisitor(): void {
    this.storage.removeItem(this.stateKey(this.visitorId()))
  }

  /* ---------------- 1.2 타임라인 ---------------- */

  getTimeline(packageId: string): Timeline {
    this.requireApp(packageId)
    const { state } = this.session()
    const membership = currentMembership(state)
    const calcs = issueDefs(state)
      .filter((def) => def.packageId === packageId)
      .map((def) => calcIssue(def, state, 'current', membership))
    const visible = [...membership.values()].filter(
      (post) => post.fixture.packageId === packageId,
    )

    const countChannels = (posts: PostState[]): ChannelCounts =>
      channelCountsOf(posts)
    const holds = visible.filter((post) => post.result === 'HOLD')
    const ungroupedHigh = visible.filter(
      (post) => post.result === 'NOT_GROUPED' && post.fixture.urgency === 'HIGH',
    )

    const notGrouped = visible.filter((post) => post.result === 'NOT_GROUPED')

    const toTimelineIssue = (calc: IssueCalc): TimelineIssue => ({
      id: calc.def.id,
      title: calc.def.title,
      typeLabel: calc.def.fixed?.typeLabel ?? 'BUG',
      urgency: calc.urgency,
      status: issueStatusOf(state, calc.def),
      empty: calc.members.length === 0,
      hasSynthetic: calc.members.some((post) => post.fixture.synthetic),
      counts: calc.counts,
      channelCounts: calc.channelCounts,
    })

    const updates: TimelineUpdate[] = UPDATES.filter(
      (update) => update.packageId === packageId,
    )
      .map((update) => ({ update, status: updateStatus(update) }))
      .sort((a, b) => {
        const rank = (status: UpdateStatus) =>
          status === 'PLANNED' ? 0 : status === 'DATE_UNKNOWN' ? 2 : 1
        return (
          rank(a.status) - rank(b.status) ||
          compareText(b.update.baseDate ?? '', a.update.baseDate ?? '') ||
          compareText(a.update.id, b.update.id)
        )
      })
      .map(({ update, status }) => {
        const planned = status === 'PLANNED'
        const registered = state.registrations.some(
          (entry) => entry.updateId === update.id,
        )
        const card = PREP_CARD_BY_UPDATE_ID.get(update.id)
        return {
          id: update.id,
          kind: update.kind,
          label: update.label,
          baseDate: update.baseDate,
          baseDateEstimated: update.baseDateEstimated,
          status,
          synthetic: update.synthetic,
          releaseNoteRegistered: planned ? registered : null,
          prepCardStatus:
            planned && registered && card ? prepCardStatusOf(card, state) : null,
          issues: calcs
            .filter((calc) => calc.baseUpdateId === update.id)
            .sort(byIssueOrder)
            .map(toTimelineIssue),
        }
      })

    const pendingPosts = POSTS.filter(
      (post) => post.seedRole === 'PENDING' && post.packageId === packageId,
    ).map((post) => ({
      id: post.id,
      channel: post.channel,
      lang: post.lang,
      preview: post.body.slice(0, PREVIEW_LENGTH),
      played: state.playedPostIds.includes(post.id),
      synthetic: post.synthetic,
    }))

    return {
      packageId,
      holdCounts: countChannels(holds),
      ungroupedHighCounts: countChannels(ungroupedHigh),
      notGroupedCounts: countChannels(notGrouped),
      pendingPosts,
      updates,
      unboundIssues: calcs
        .filter((calc) => calc.baseUpdateId === null)
        .sort(byIssueOrder)
        .map(toTimelineIssue),
    }
  }

  /* ---------------- 1.3 이슈 ---------------- */

  private buildIssueDetail(
    state: VisitorState,
    def: IssueDef,
    mode: Mode,
  ): IssueDetail {
    const membership =
      mode === 'basis' ? basisMembership(state) : currentMembership(state)
    const calc = calcIssue(def, state, mode, membership)
    const fixed = def.fixed
    return {
      id: def.id,
      packageId: def.packageId,
      title: def.title,
      typeLabel: fixed?.typeLabel ?? 'BUG',
      urgency: calc.urgency,
      origin: def.origin,
      status: issueStatusOf(state, def),
      empty: calc.members.length === 0,
      hasSynthetic: calc.members.some((post) => post.fixture.synthetic),
      summary: fixed ? summaryOf(state, fixed, mode) : null,
      summaryStale: calc.stale,
      impact: impactOf(calc),
      channelCounts: calc.channelCounts,
      affectedVersions: calc.affectedVersions,
      missingInfo: calc.missingInfo,
      actions: fixed ? fixed.actions : [],
      manualStale: calc.stale,
      drafts: fixed && mode === 'current' ? draftRefsOf(state, fixed) : [],
      preparedBy: null,
      resolution: null,
      countsVersion: mode === 'current' ? calc.countsVersion : null,
    }
  }

  getIssue(issueId: string): IssueDetail {
    const { state } = this.session()
    return this.buildIssueDetail(state, this.findIssueDef(state, issueId), 'current')
  }

  getIssueSnapshot(issueId: string): IssueDetail {
    const { state } = this.session()
    const def = this.findIssueDef(state, issueId)
    if (!def.fixed) fail('NOT_FOUND')
    return this.buildIssueDetail(state, def, 'basis')
  }

  getIssuePosts(issueId: string, query?: IssuePostsQuery): PostPage {
    const { state } = this.session()
    if (query?.at !== undefined && query.at !== BASIS_AT) fail('INVALID_REQUEST')
    const key = query?.missingInfoKey
    if (key !== undefined && !INFO_KEYS.has(key)) fail('INVALID_REQUEST')
    parsePage(query)

    const def = this.findIssueDef(state, issueId)
    const basis = query?.at === BASIS_AT
    if (basis && !def.fixed) fail('NOT_FOUND')
    const membership = basis ? basisMembership(state) : currentMembership(state)
    let members = membersOf(membership, issueId)
    if (key !== undefined) {
      const infoKey = key as InfoKey
      members = members.filter(
        (post) =>
          isTarget(post.fixture, infoKey) &&
          !isConfirmed(post.fixture, infoKey),
      )
    }
    return paginate(members, query)
  }

  getHolds(packageId: string, query?: { page?: number; size?: number }): PostPage {
    this.requireApp(packageId)
    const { state } = this.session()
    const posts = [...currentMembership(state).values()]
      .filter(
        (post) => post.fixture.packageId === packageId && post.result === 'HOLD',
      )
      .sort(byUrgencyThenDate)
    return paginate(posts, query)
  }

  getUngrouped(
    packageId: string,
    query?: { page?: number; size?: number },
  ): PostPage {
    this.requireApp(packageId)
    const { state } = this.session()
    const posts = [...currentMembership(state).values()]
      .filter(
        (post) =>
          post.fixture.packageId === packageId &&
          post.result === 'NOT_GROUPED' &&
          post.fixture.urgency === 'HIGH',
      )
      .sort(byUrgencyThenDate)
    return paginate(posts, query)
  }

  /**
   * 묶지 않은 글 전부(긴급도 무관, 그 외로 닫은 글 포함). 순서와 쪽 나누기는 getUngrouped와 같다.
   * GET /apps/{packageId}/not-grouped(04-api 1.3)의 가짜 구현이다.
   */
  getNotGrouped(
    packageId: string,
    query?: { page?: number; size?: number },
  ): PostPage {
    this.requireApp(packageId)
    const { state } = this.session()
    const posts = [...currentMembership(state).values()]
      .filter(
        (post) =>
          post.fixture.packageId === packageId && post.result === 'NOT_GROUPED',
      )
      .sort(byUrgencyThenDate)
    return paginate(posts, query)
  }

  getIssueOptions(packageId: string): IssueOptions {
    this.requireApp(packageId)
    const { state } = this.session()
    const membership = currentMembership(state)
    return {
      items: issueDefs(state)
        .filter((def) => def.packageId === packageId)
        .map((def) => ({
          id: def.id,
          title: def.title,
          origin: def.origin,
          empty: membersOf(membership, def.id).length === 0,
        })),
    }
  }

  movePost(postId: string, request: MoveRequest): MoveResponse {
    if (!isPlainObject(request)) fail('INVALID_REQUEST')
    const target: unknown = request.target
    if (target !== 'ISSUE' && target !== 'NEW_ISSUE' && target !== 'OTHER') {
      fail('INVALID_REQUEST')
    }
    let title = ''
    if (request.target === 'ISSUE') {
      if (typeof request.issueId !== 'string' || request.issueId === '') {
        fail('INVALID_REQUEST')
      }
    }
    if (request.target === 'NEW_ISSUE') {
      title = typeof request.title === 'string' ? request.title.trim() : ''
      if (title.length < 1 || title.length > NEW_ISSUE_TITLE_MAX) {
        fail('INVALID_REQUEST')
      }
    }

    const session = this.session()
    const { state } = session
    const membership = currentMembership(state)
    const defs = issueDefs(state)
    const current = membership.get(postId)
    // 옮길 수 있는 글: 보이는 이슈에 속한 글이나 보류 글(4.1)
    const inVisibleIssue =
      current?.issueId != null && defs.some((def) => def.id === current.issueId)
    if (!current || (current.result !== 'HOLD' && !inVisibleIssue)) {
      fail('NOT_FOUND')
    }

    const at = this.nowIso()
    const fromIssueId = current.issueId
    let toIssueId: string | null = null

    if (request.target === 'ISSUE') {
      const destination = defs.find((def) => def.id === request.issueId)
      if (!destination) fail('NOT_FOUND')
      if (destination.packageId !== current.fixture.packageId) {
        fail('INVALID_MOVE')
      }
      if (destination.id === fromIssueId) fail('INVALID_MOVE')
      toIssueId = destination.id
      state.moves.push({ postId, target: 'ISSUE', issueId: toIssueId, at })
    } else if (request.target === 'NEW_ISSUE') {
      toIssueId = this.newVisitorIssueId(defs)
      state.visitorIssues.push({
        id: toIssueId,
        packageId: current.fixture.packageId,
        title,
        createdAt: at,
      })
      state.moves.push({ postId, target: 'ISSUE', issueId: toIssueId, at })
    } else {
      if (current.result !== 'HOLD') fail('INVALID_MOVE')
      state.moves.push({ postId, target: 'OTHER', issueId: null, at })
    }

    this.save(session)
    const moved = currentMembership(state).get(postId)
    if (!moved) fail('INTERNAL_ERROR')
    return {
      post: toPost(moved),
      fromIssueId,
      toIssueId,
      affectedIssueIds: [fromIssueId, toIssueId].filter(
        (id): id is string => id !== null,
      ),
    }
  }

  private newVisitorIssueId(defs: IssueDef[]): string {
    const taken = new Set(defs.map((def) => def.id))
    for (;;) {
      const suffix = Math.random()
        .toString(16)
        .slice(2, 2 + VISITOR_ISSUE_SUFFIX_LENGTH)
        .padEnd(VISITOR_ISSUE_SUFFIX_LENGTH, '0')
      const id = `${VISITOR_ISSUE_PREFIX}${suffix}`
      if (!taken.has(id)) return id
    }
  }

  getClause(clauseId: string): ManualClause {
    this.visitorId()
    let id = clauseId
    try {
      id = decodeURIComponent(clauseId)
    } catch {
      id = clauseId
    }
    const clause = CLAUSE_BY_ID.get(id)
    if (!clause) fail('NOT_FOUND')
    return clause
  }

  /* ---------------- 1.4 초안과 승인 ---------------- */

  private buildDraft(state: VisitorState, fixture: FixtureDraft): Draft {
    const def = this.findIssueDef(state, fixture.issueId)
    const calc = calcIssue(def, state, 'current', currentMembership(state))
    const record = state.draftDecisions[fixture.id]
    const approval: DraftApproval | null = record
      ? { ...record.approval, postCountNow: calc.members.length }
      : null
    const base = {
      id: fixture.id,
      issueId: fixture.issueId,
      status: draftStatusOf(state, fixture.id),
      narrativeStale: calc.stale,
      countsVersion: calc.countsVersion,
      approval,
    }
    if (fixture.kind === 'TICKET') {
      return {
        ...base,
        kind: 'TICKET',
        editable: { ...fixture.editable, ...(record?.edits ?? {}) },
        locked: this.ticketLocked(fixture, calc),
      }
    }
    return {
      ...base,
      kind: 'QUESTION',
      editable: { ...fixture.editable, ...(record?.edits ?? {}) },
      locked: this.questionLocked(fixture, calc),
    }
  }

  private ticketLocked(
    fixture: FixtureDraft & { kind: 'TICKET' },
    calc: IssueCalc,
  ) {
    const issue = calc.def.fixed
    if (!issue) fail('INTERNAL_ERROR')
    // 4.2: Spring이 채우는 칸은 현재 소속으로 다시 센 값. 글이 0건이라 기준 업데이트가 없으면
    // 계약상 baseUpdate가 null일 수 없어 고정 소속의 기준 업데이트를 보여 준다(대표 글은 0건)
    const currentBase = calc.baseUpdateId
      ? UPDATE_BY_ID.get(calc.baseUpdateId)
      : undefined
    const base =
      currentBase ?? basisBaseUpdateOf(issue.id, issue.packageId)
    if (!base) fail('INTERNAL_ERROR')
    // 대표 글: 현재 소속의 관련 리뷰 중 기준 업데이트의 후 기간에 들고 본문이 긴 순(3.4)
    const afterFrom = base.baseDate ?? ''
    const afterTo = addDays(afterFrom, WINDOW_DAYS - 1)
    const representativePosts = calc.members
      .filter(
        (post) =>
          post.fixture.channel === 'REVIEW' &&
          isWithin(post.fixture.postedOn, afterFrom, afterTo),
      )
      .sort(
        (a, b) =>
          b.fixture.body.length - a.fixture.body.length ||
          compareText(a.fixture.id, b.fixture.id),
      )
      .slice(0, REPRESENTATIVE_POST_MAX)
      .map(toPost)
    return {
      affectedVersions: calc.affectedVersions,
      beforeAfter: calc.counts,
      baseUpdate: toBaseUpdate(base),
      baseDateNote: fixture.baseDateNote,
      representativePosts,
      relatedChangeItem: issue.relatedChangeItem,
      clauses: fixture.clauseIds.map(clauseRef),
    }
  }

  private questionLocked(
    fixture: FixtureDraft & { kind: 'QUESTION' },
    calc: IssueCalc,
  ) {
    return {
      missingSummary: calc.missingInfo.map((row) => ({
        infoKey: row.infoKey,
        label: row.label,
        required: row.required,
        missing: row.missing,
      })),
      clauses: fixture.clauseIds.map(clauseRef),
    }
  }

  getDraft(draftId: string): Draft {
    const { state } = this.session()
    const fixture = DRAFT_BY_ID.get(draftId)
    if (!fixture) fail('NOT_FOUND')
    return this.buildDraft(state, fixture)
  }

  decideDraft(draftId: string, request: DecisionRequest): DecisionResponse {
    const session = this.session()
    const { state } = session
    const fixture = DRAFT_BY_ID.get(draftId)
    if (!fixture) fail('NOT_FOUND')
    if (!isPlainObject(request)) fail('INVALID_REQUEST')
    const action = readAction(request.action)
    if (typeof request.countsVersion !== 'string' || request.countsVersion === '') {
      fail('INVALID_REQUEST')
    }
    const edits = readEdits(
      request.editable,
      EDITABLE_KEYS[fixture.kind],
      (_key, value) => typeof value === 'string',
    )
    const reject = readRejectReason(
      action,
      request.rejectReasonCode,
      request.rejectReasonText,
    )
    const previous = state.draftDecisions[draftId]
    if (previous?.approval.action === 'APPROVE') fail('ALREADY_DECIDED')

    const def = this.findIssueDef(state, fixture.issueId)
    const calc = calcIssue(def, state, 'current', currentMembership(state))
    if (calc.countsVersion !== request.countsVersion) fail('COUNTS_CHANGED')

    const original = fixture.editable as unknown as Record<string, unknown>
    const merged = { ...original, ...(previous?.edits ?? {}), ...edits }
    const cumulativeEdits = diffFromOriginal(original, merged)
    const current = this.buildDraft(state, fixture)

    state.draftDecisions[draftId] = {
      edits: cumulativeEdits,
      approval: {
        action,
        edited: Object.keys(cumulativeEdits).length > 0,
        decidedAt: this.nowIso(),
        recordLabel:
          action === 'REJECT'
            ? RECORD_LABEL_REJECTED
            : fixture.kind === 'TICKET'
              ? RECORD_LABEL_TICKET
              : RECORD_LABEL_QUESTION,
        body: {
          editable: merged,
          locked: current.locked as unknown as Record<string, unknown>,
        },
        countsAtDecision: calc.counts,
        channelCountsAtDecision: calc.channelCounts,
        postCountAtDecision: calc.members.length,
        rejectReasonCode: reject.code,
        rejectReasonText: reject.text,
      },
    }
    this.save(session)
    return {
      draft: this.buildDraft(state, fixture),
      issueStatus: issueStatusOf(state, def),
    }
  }

  /* ---------------- 1.5 준비 카드 ---------------- */

  private plannedUpdate(updateId: string): FixtureUpdate {
    const update = UPDATE_BY_ID.get(updateId)
    if (!update) fail('NOT_FOUND')
    return update
  }

  private isRegistered(state: VisitorState, updateId: string): boolean {
    return state.registrations.some((entry) => entry.updateId === updateId)
  }

  registerReleaseNote(updateId: string): RegisterReleaseNoteResponse {
    const { state } = this.session()
    const update = this.plannedUpdate(updateId)
    if (updateStatus(update) !== 'PLANNED') fail('INVALID_REQUEST')
    const card = PREP_CARD_BY_UPDATE_ID.get(updateId)
    if (!card) fail('NOT_FOUND')
    return {
      prepCardId: card.id,
      runId: card.runId,
      alreadyRegistered: this.isRegistered(state, updateId),
    }
  }

  private buildPrepItem(
    state: VisitorState,
    item: FixturePrepItem,
  ): PrepCardItem {
    const record = state.prepItemDecisions[item.id]
    let observed: PrepCardItem['observed'] = null
    if (item.basisType === 'PAST_ISSUE' && item.observedIssueId) {
      const issue = FIXED_ISSUE_BY_ID.get(item.observedIssueId)
      if (!issue) fail('INTERNAL_ERROR')
      // 3.6 건수 채우기: 근거 기준 시각(고정 소속)의 기준 업데이트를 복사해 둔 값
      const basisMembers = membersOf(basisMembership(state), issue.id)
      const baseId = chooseBaseUpdate(issue.packageId, basisMembers)
      const base = baseId ? UPDATE_BY_ID.get(baseId) : undefined
      if (!base) fail('INTERNAL_ERROR')
      const currentMembers = membersOf(currentMembership(state), issue.id)
      const channelCounts = channelCountsOf(basisMembers)
      observed = {
        issue: { id: issue.id, title: issue.title },
        evidenceLabel:
          channelCounts.review > 0
            ? `실제 리뷰 ${channelCounts.review}건`
            : EVIDENCE_SYNTHETIC_ONLY,
        baseUpdate: toBaseUpdate(base),
        counts: countsFor(base.id, basisMembers),
        currentCounts: countsFor(base.id, currentMembers),
        channelCounts,
        currentChannelCounts: channelCountsOf(currentMembers),
      }
    }
    return {
      id: item.id,
      seq: item.seq,
      status: prepItemStatusOf(state, item),
      changeItem: item.changeItem,
      basisType: item.basisType,
      basisReason: item.basisReason,
      observed,
      linkedChange: item.linkedChange,
      clauses: item.clauseIds.map(clauseRef),
      editable: { ...item.editable, ...(record?.edits ?? {}) },
      approval: record ? record.approval : null,
    }
  }

  private buildPrepCard(
    state: VisitorState,
    card: FixturePrepCard,
  ): RegisteredPrepCard {
    const update = this.plannedUpdate(card.updateId)
    return {
      registered: true,
      id: card.id,
      updateId: card.updateId,
      updateLabel: update.label,
      status: prepCardStatusOf(card, state),
      basisAt: card.basisAt,
      synthetic: card.synthetic,
      items: card.items.map((item) => this.buildPrepItem(state, item)),
    }
  }

  getPrepCard(updateId: string): PrepCard {
    const { state } = this.session()
    this.plannedUpdate(updateId)
    const card = PREP_CARD_BY_UPDATE_ID.get(updateId)
    if (!card || !this.isRegistered(state, updateId)) {
      return { registered: false }
    }
    return this.buildPrepCard(state, card)
  }

  private prepItemRecord(
    item: FixturePrepItem,
    action: DecisionAction,
    edits: Record<string, unknown>,
    reject: { code: string | null; text: string | null },
    state: VisitorState,
  ): PrepItemDecisionRecord {
    const original = item.editable as unknown as Record<string, unknown>
    const previous = state.prepItemDecisions[item.id]
    const merged = { ...original, ...(previous?.edits ?? {}), ...edits }
    const cumulativeEdits = diffFromOriginal(original, merged)
    const view = this.buildPrepItem(state, item)
    return {
      edits: cumulativeEdits,
      approval: {
        action,
        edited: Object.keys(cumulativeEdits).length > 0,
        decidedAt: this.nowIso(),
        recordLabels:
          action === 'APPROVE'
            ? [...PREP_ITEM_APPROVE_LABELS]
            : [...PREP_ITEM_REJECT_LABELS],
        body: {
          editable: merged,
          locked: {
            changeItem: view.changeItem,
            basisType: view.basisType,
            basisReason: view.basisReason,
            observed: view.observed,
            linkedChange: view.linkedChange,
            clauses: view.clauses,
          },
        },
        rejectReasonCode: reject.code,
        rejectReasonText: reject.text,
      },
    }
  }

  decidePrepCardItem(
    itemId: string,
    request: PrepCardItemDecisionRequest,
  ): PrepCardItemDecisionResponse {
    const session = this.session()
    const { state } = session
    const card = PREP_CARDS.find((entry) =>
      entry.items.some((item) => item.id === itemId),
    )
    const item = card?.items.find((entry) => entry.id === itemId)
    if (!card || !item) fail('NOT_FOUND')
    if (!isPlainObject(request)) fail('INVALID_REQUEST')
    const action = readAction(request.action)
    const edits = readEdits(
      request.editable,
      PREP_CARD_EDITABLE_KEYS,
      (key, value) =>
        key === 'expectedInquiries'
          ? isStringArray(value)
          : typeof value === 'string',
    )
    const reject = readRejectReason(
      action,
      request.rejectReasonCode,
      request.rejectReasonText,
    )
    if (!this.isRegistered(state, card.updateId)) fail('NOT_REGISTERED')
    if (prepItemStatusOf(state, item) === 'APPROVED') fail('ALREADY_DECIDED')

    state.prepItemDecisions[item.id] = this.prepItemRecord(
      item,
      action,
      edits,
      reject,
      state,
    )
    this.save(session)
    return {
      item: this.buildPrepItem(state, item),
      cardStatus: prepCardStatusOf(card, state),
    }
  }

  approveAllPrepCard(cardId: string): RegisteredPrepCard {
    const session = this.session()
    const { state } = session
    const card = PREP_CARD_BY_ID.get(cardId)
    if (!card) fail('NOT_FOUND')
    if (!this.isRegistered(state, card.updateId)) fail('NOT_REGISTERED')
    for (const item of card.items) {
      if (prepItemStatusOf(state, item) !== 'PENDING') continue
      state.prepItemDecisions[item.id] = this.prepItemRecord(
        item,
        'APPROVE',
        {},
        { code: null, text: null },
        state,
      )
    }
    this.save(session)
    return this.buildPrepCard(state, card)
  }

  /* ---------------- 1.6 재생 ---------------- */

  playPendingPost(postId: string): PlayResponse {
    const { state } = this.session()
    const replay = REPLAY_BY_POST_ID.get(postId)
    const post = POST_BY_ID.get(postId)
    if (!replay || !post || post.seedRole !== 'PENDING') fail('NOT_FOUND')
    return {
      runId: replay.runId,
      alreadyApplied: state.playedPostIds.includes(postId),
    }
  }

  /** 재생할 수 있는 실행이면 단계 목록, 아니면 null(재생 대기 글과 예정 업데이트의 준비 카드만, 4.5) */
  describeRun(runId: string): RunScript | null {
    const replay = REPLAY_BY_RUN_ID.get(runId)
    if (replay) return { kind: 'POST', steps: replay.steps }
    const card = PREP_CARD_BY_RUN_ID.get(runId)
    const update = card ? UPDATE_BY_ID.get(card.updateId) : undefined
    if (card && update && updateStatus(update) === 'PLANNED') {
      return { kind: 'PREP_CARD', steps: [...PREP_RUN_STEPS] }
    }
    return null
  }

  /** 마지막 단계 뒤, run.completed 직전에 반영한다. 이미 반영됐으면 applied: false */
  completeRun(runId: string): RunCompleted {
    const session = this.session()
    const { state } = session
    const replay = REPLAY_BY_RUN_ID.get(runId)
    if (replay) {
      const applied = !state.playedPostIds.includes(replay.postId)
      if (applied) {
        state.playedPostIds.push(replay.postId)
        this.save(session)
      }
      const postState = currentMembership(state).get(replay.postId)
      if (!postState) fail('INTERNAL_ERROR')
      return {
        runId,
        applied,
        affectedIssueIds: postState.issueId ? [postState.issueId] : [],
        post: toPost(postState),
      }
    }
    const card = PREP_CARD_BY_RUN_ID.get(runId)
    if (!card) fail('NOT_FOUND')
    const applied = !this.isRegistered(state, card.updateId)
    if (applied) {
      state.registrations.push({ updateId: card.updateId, at: this.nowIso() })
      this.save(session)
    }
    return { runId, applied, prepCardId: card.id }
  }
}

/** 고정 데이터의 초기 소속으로 정한 이슈의 기준 업데이트(C-10) */
function basisBaseUpdateOf(
  issueId: string,
  packageId: string,
): FixtureUpdate | undefined {
  const basisMembers = POSTS.filter(
    (post) => post.seedRole === 'INITIAL' && post.issueId === issueId,
  ).map(initialPostState)
  const baseId = chooseBaseUpdate(packageId, basisMembers)
  return baseId ? UPDATE_BY_ID.get(baseId) : undefined
}
