// React ↔ Spring API 타입 (docs/planning/04-api.md 0.2, 0.3, 1.1~1.6)
// 1.7(해결 확인과 답변, 2순위)은 옮기지 않는다. 날짜는 YYYY-MM-DD, 시각은 ISO 8601 문자열이다.

/* ------------------------------------------------------------------ */
/* 열거 값                                                              */
/* ------------------------------------------------------------------ */

/** 마켓 (0.3 Count. 순서는 JP, KR) */
export type Market = 'JP' | 'KR'

/** 글 채널 (0.3 Post). 04-api에 값 목록이 없고 예시와 본문에 나온 값만 적었다. */
export type Channel = 'REVIEW' | 'INQUIRY'

/** 글 언어 (0.3 Post) */
export type Lang = 'ja' | 'ko'

/** 전후 건수 판단 (0.3 Count) */
export type Verdict =
  | 'INCREASE'
  | 'NO_CHANGE'
  | 'DECREASE'
  | 'LOW_SAMPLE'
  | 'OUT_OF_RANGE'

/** verdict가 OUT_OF_RANGE일 때의 이유 (0.3 Count): 수집 기간 부족 / 처리 범위 밖 */
export type OutOfRangeReason = 'COLLECTION' | 'PROCESSING'

/** 글 처리 결과 (0.3 Post) */
export type PostResult =
  | 'ATTACHED'
  | 'NEW_ISSUE'
  | 'HOLD'
  | 'NOT_GROUPED'
  | 'UNPROCESSED'

/** 보류 이유 (0.3 Post) */
export type HoldReason =
  | 'SYMPTOM_UNKNOWN'
  | 'STAGE_UNKNOWN'
  | 'APP_UNKNOWN'
  | 'INVALID_OUTPUT'
  | 'PROCESS_FAILED'
  | 'NEW_ISSUE_CANDIDATE'

/** 글·이슈 유형 (0.3 Post) */
export type TypeLabel = 'BUG' | 'ACCOUNT' | 'REPORT' | 'OTHER'

/** 긴급도 (0.3 Post). null이면 화면은 "긴급도 없음" */
export type Urgency = 'HIGH' | 'NORMAL' | 'LOW'

/** 업데이트 상태 (1.2) */
export type UpdateStatus = 'PLANNED' | 'WATCHING' | 'CLOSED' | 'DATE_UNKNOWN'

/** 이슈 상태 (1.3, 1.4 issueStatus) */
export type IssueStatus = 'OPEN' | 'TICKET_APPROVED' | 'RESOLVED' | 'ANSWERED'

/** 이슈 출처 (1.3) */
export type IssueOrigin = 'FIXED' | 'PENDING_REPLAY' | 'VISITOR'

/** 초안 종류 (1.3 drafts[], 1.4). ANSWER(2순위)는 뺐다. */
export type DraftKind = 'TICKET' | 'QUESTION'

/** 초안 상태 (1.3, 1.4). 준비 카드 항목의 status에도 이 값을 쓴다(04-api에 항목 상태 값 목록 없음). */
export type DraftStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED'

/** 티켓 심각도 (1.4). 04-api에 값 목록 없음: HIGH/LOW 외에 MEDIUM은 화면 문구에서 추정한 값이다. */
export type Severity = string

/** 승인 결정 (1.4, 1.5) */
export type DecisionAction = 'APPROVE' | 'REJECT'

/** 준비 카드 항목의 근거 종류 (1.5) */
export type BasisType = 'PAST_ISSUE' | 'MANUAL' | 'NONE'

/** 준비 카드 상태 (1.2, 1.5) */
export type PrepCardStatus = 'IN_PROGRESS' | 'READY' | 'REJECTED'

/** 재생 단계 상태 (1.6) */
export type StepStatus = 'DONE' | 'FAILED' | 'SKIPPED'

/** 재생 종류 (1.6 run.started) */
export type RunKind = 'POST' | 'PREP_CARD'

/** 이슈로 옮기는 대상 (1.3 move) */
export type MoveTarget = 'ISSUE' | 'NEW_ISSUE' | 'OTHER'

/** 오류 코드 (0.2) */
export type ErrorCode =
  | 'VISITOR_ID_REQUIRED'
  | 'INVALID_REQUEST'
  | 'LOCKED_FIELD'
  | 'REJECT_REASON_REQUIRED'
  | 'NOT_FOUND'
  | 'COUNTS_CHANGED'
  | 'ALREADY_DECIDED'
  | 'NOT_REGISTERED'
  | 'NOT_RESOLVED'
  | 'INVALID_MOVE'
  | 'INTERNAL_ERROR'

/* ------------------------------------------------------------------ */
/* 0.1 공통, 0.2 오류                                                    */
/* ------------------------------------------------------------------ */

/** 페이지가 있는 목록 (0.1). page는 0부터, size는 1~20 */
export interface Page<T> {
  items: T[]
  page: number
  size: number
  total: number
}

/** 오류 응답 본문 (0.2). message는 화면에 그대로 보여 줄 수 있는 한국어 문장 */
export interface ApiErrorBody {
  code: ErrorCode
  message: string
}

/* ------------------------------------------------------------------ */
/* 0.3 공통 객체                                                         */
/* ------------------------------------------------------------------ */

/** 전후 건수 한쪽 구간 (0.3 Count) */
export interface CountPeriod {
  related: number
  total: number
  versionUnknown: number
  from: string
  to: string
}

/** 전후 건수 한 줄, 마켓 하나 (0.3) */
export interface Count {
  market: Market
  before: CountPeriod
  after: CountPeriod
  verdict: Verdict
  /** verdict가 OUT_OF_RANGE일 때만 값이 있고 그 밖은 null */
  outOfRangeReason: OutOfRangeReason | null
}

/** 기준 업데이트 요약 (0.3 Impact, 1.4 티켓, 1.5 준비 카드). baseDateEstimated면 "추정 출시일(첫 리뷰 기준)" 표시 */
export interface BaseUpdate {
  id: string
  label: string
  baseDate: string
  baseDateEstimated: boolean
}

/** 기준일이 겹치는 다른 업데이트 (0.3 Impact.overlaps) */
export interface OverlapUpdate {
  id: string
  label: string
  baseDate: string
}

/**
 * 업데이트에 딸린 변경 항목 요약 (0.3 Impact.relatedChangeItem, 1.4 티켓).
 * kind는 04-api에 값 목록 없음(예: EVENT).
 */
export interface RelatedChangeItem {
  id: string
  kind: string
  title: string
  synthetic: boolean
}

/** 업데이트 영향 (0.3) */
export interface Impact {
  /** null이면 "기준 업데이트 없음"이고 counts는 빈 배열 */
  baseUpdate: BaseUpdate | null
  /** 그 앱의 마켓마다 한 줄. 순서는 JP, KR */
  counts: Count[]
  overlaps: OverlapUpdate[]
  /** 방문자가 정정한 이슈(VISITOR) 등에서는 null */
  relatedChangeItem: RelatedChangeItem | null
  reason: string
  evidenceInsufficient: boolean
  /** true면 relatedChangeItem·reason이 "정정 전 기준 · 다시 계산하지 않음". counts는 언제나 현재 값 */
  stale: boolean
}

/** 채널별 건수 (0.3) */
export interface ChannelCounts {
  review: number
  inquiry: number
}

/** 영향받는 버전별 건수 한 줄 (0.3). version이 null이면 버전 미상 */
export interface AffectedVersion {
  version: string | null
  count: number
}

/** 영향받는 버전 목록 (0.3) */
export type AffectedVersions = AffectedVersion[]

/** 글 요약: 글이 말하는 내용을 한두 문장으로, 세 언어로 적은 것. 시드 처리 때 만들어 저장한다 */
export interface PostSummary {
  ko: string
  ja: string
  en: string
}

/** 글 한 건 (0.3). 리뷰 본문은 excerpt(앞 200자)만 준다 */
export interface Post {
  id: string
  channel: Channel
  /** INQUIRY는 null */
  market: Market | null
  lang: Lang
  postedOn: string
  /** INQUIRY는 null */
  rating: number | null
  /** INQUIRY는 null */
  appVersion: string | null
  excerpt: string
  excerptTruncated: boolean
  /** 2순위: 일본어 글의 한국어 기계 번역. 없으면 null */
  excerptKo: string | null
  /** 저장된 요약이 없으면 null. 화면은 화면 언어의 요약을 발췌 아래에 보인다 */
  summary: PostSummary | null
  synthetic: boolean
  result: PostResult
  /** result가 HOLD일 때만 값이 있고 그 밖은 null */
  holdReason: HoldReason | null
  /** 1단계 값이 저장되지 않은 글은 null("유형 없음") */
  typeLabel: TypeLabel | null
  /** 버그 증상이 있을 때만 */
  symptomKo: string | null
  /** 3단계까지 간 글에만 */
  stage: string | null
  /** 시드 처리 때의 소속 이유. 묶기 판단까지 가지 않은 글은 null */
  reason: string | null
  /** null이면 화면은 "긴급도 없음" */
  urgency: Urgency | null
  urgencyReason: string | null
  issueId: string | null
  /** 방문자가 옮긴 글이면 true */
  moved: boolean
}

/** 매뉴얼 조항 참조 (0.3) */
export interface ClauseRef {
  id: string
  number: string
  title: string
  synthetic: boolean
}

/* ------------------------------------------------------------------ */
/* 1.1 기본 정보                                                         */
/* ------------------------------------------------------------------ */

/** 처리 대상 앱 (1.1 GET /meta) */
export interface MetaApp {
  packageId: string
  nameKo: string
  nameJa: string
  processed: boolean
}

/** 반려 사유 선택지 (1.1 GET /meta). code는 04-api에 값 목록 없음(예: WRONG_ISSUE, OTHER) */
export interface RejectReason {
  code: string
  label: string
}

/** GET /meta */
export interface Meta {
  demoDate: string
  banner: string
  windowDays: number
  apps: MetaApp[]
  rejectReasons: RejectReason[]
}

/* ------------------------------------------------------------------ */
/* 1.2 타임라인                                                          */
/* ------------------------------------------------------------------ */

/** 재생 대기 글 (1.2 pendingPosts[]). preview는 본문 앞 40자 */
export interface PendingPost {
  id: string
  channel: Channel
  lang: Lang
  preview: string
  played: boolean
  synthetic: boolean
}

/** 타임라인 안의 이슈 한 줄 (1.2 issues[], unboundIssues[]). counts는 그 업데이트 기준 */
export interface TimelineIssue {
  id: string
  title: string
  typeLabel: TypeLabel
  /** 묶인 글 중 가장 높은 긴급도. 없으면 null */
  urgency: Urgency | null
  status: IssueStatus
  empty: boolean
  hasSynthetic: boolean
  /** unboundIssues의 이슈는 빈 배열 */
  counts: Count[]
  channelCounts: ChannelCounts
}

/** 타임라인의 업데이트 한 칸 (1.2 updates[]) */
export interface TimelineUpdate {
  id: string
  /** 04-api에 값 목록 없음(예: VERSION) */
  kind: string
  label: string
  /** status가 DATE_UNKNOWN이면 null */
  baseDate: string | null
  baseDateEstimated: boolean
  status: UpdateStatus
  synthetic: boolean
  /** 예정 업데이트만 true/false, 그 밖은 null */
  releaseNoteRegistered: boolean | null
  /** 예정 업데이트에서 등록 뒤에만 값이 있다 */
  prepCardStatus: PrepCardStatus | null
  issues: TimelineIssue[]
}

/** GET /apps/{packageId}/timeline. 순서는 서버가 정한 그대로 그리고 다시 정렬하지 않는다 */
export interface Timeline {
  packageId: string
  holdCounts: ChannelCounts
  ungroupedHighCounts: ChannelCounts
  /** 그 방문자에게 NOT_GROUPED로 보이는 글 전부(긴급도 무관, 그 외로 닫은 글 포함). review + inquiry는 not-grouped 목록의 total과 같다 */
  notGroupedCounts: ChannelCounts
  pendingPosts: PendingPost[]
  updates: TimelineUpdate[]
  unboundIssues: TimelineIssue[]
}

/* ------------------------------------------------------------------ */
/* 1.3 이슈                                                              */
/* ------------------------------------------------------------------ */

/** 이슈에서 빠진 정보 한 줄 (1.3 missingInfo[]). infoKey는 04-api에 값 목록 없음(예: DEVICE) */
export interface MissingInfo {
  infoKey: string
  label: string
  /** 대상 글 수(n) */
  required: number
  /** 확인되지 않은 글 수(m) */
  missing: number
  clause: ClauseRef
}

/**
 * 다음 할 일 한 줄 (1.3 actions[]).
 * kind는 04-api에 값 목록 없음(예: NEXT_STEP). owner·due·done이 null이면 "확인된 정보 없음".
 */
export interface IssueAction {
  kind: string
  text: string
  clause: ClauseRef
  owner: string | null
  due: string | null
  /** 04-api에 값 형식 없음: 완료 여부로 보고 boolean | null로 둠 */
  done: boolean | null
}

/** 이슈에 딸린 초안 참조 (1.3 drafts[]) */
export interface DraftRef {
  id: string
  kind: DraftKind
  status: DraftStatus
}

/** 2순위: 준비 카드에서 대비한 문제 (1.3 preparedBy) */
export interface PreparedBy {
  prepCardItemId: string
  watchItem: string
}

/** 2순위: 해결 확인 기록 (1.3 resolution) */
export interface Resolution {
  memo: string
  resolvedAt: string
}

/** GET /issues/{issueId}, GET /issues/{issueId}/snapshot?at=basis (snapshot은 drafts가 빈 배열, countsVersion이 null) */
export interface IssueDetail {
  id: string
  packageId: string
  title: string
  /** 1순위에서는 항상 BUG */
  typeLabel: TypeLabel
  urgency: Urgency | null
  origin: IssueOrigin
  status: IssueStatus
  empty: boolean
  hasSynthetic: boolean
  /** origin이 VISITOR면 null */
  summary: string | null
  /** true면 "정정 전 기준 · 다시 계산하지 않음" */
  summaryStale: boolean
  impact: Impact
  channelCounts: ChannelCounts
  affectedVersions: AffectedVersions
  missingInfo: MissingInfo[]
  /** origin이 VISITOR면 빈 배열 */
  actions: IssueAction[]
  manualStale: boolean
  /** origin이 VISITOR이거나 snapshot이면 빈 배열 */
  drafts: DraftRef[]
  preparedBy: PreparedBy | null
  resolution: Resolution | null
  /** snapshot에서는 null */
  countsVersion: string | null
}

/** GET /issues/{issueId}/posts 쿼리 (1.3). at은 basis만 받는다 */
export interface IssuePostsQuery {
  page?: number
  size?: number
  missingInfoKey?: string
  at?: 'basis'
}

/** 글 목록 응답 (issues/{id}/posts, holds, ungrouped) */
export type PostPage = Page<Post>

/** "옮기기"에서 고를 이슈 한 줄 (1.3 GET /apps/{packageId}/issues) */
export interface IssueOption {
  id: string
  title: string
  origin: IssueOrigin
  empty: boolean
}

/** GET /apps/{packageId}/issues 응답 (페이지 없음) */
export interface IssueOptions {
  items: IssueOption[]
}

/** POST /posts/{postId}/move 요청. 셋 중 하나 (1.3) */
export type MoveRequest =
  | { target: 'ISSUE'; issueId: string }
  /** title은 1~60자 */
  | { target: 'NEW_ISSUE'; title: string }
  /** "그 외로 닫기". 보류 글에만 쓸 수 있다 */
  | { target: 'OTHER' }

/** POST /posts/{postId}/move 응답. 프론트는 affectedIssueIds의 이슈와 타임라인을 다시 불러온다 */
export interface MoveResponse {
  post: Post
  fromIssueId: string | null
  toIssueId: string | null
  affectedIssueIds: string[]
}

/** GET /manual/clauses/{clauseId} (1.3). kind는 04-api에 값 목록 없음(예: REQUIRED_INFO) */
export interface ManualClause {
  id: string
  number: string
  kind: string
  title: string
  body: string
  synthetic: boolean
}

/* ------------------------------------------------------------------ */
/* 1.4 초안과 승인                                                       */
/* ------------------------------------------------------------------ */

/** 승인 기록의 본문 사본 (1.4 approval.body) */
export interface ApprovalBody {
  editable: Record<string, unknown>
  locked: Record<string, unknown>
}

/** 초안의 승인·반려 기록 (1.4 approval) */
export interface DraftApproval {
  action: DecisionAction
  /** 수정 후 승인이면 true */
  edited: boolean
  decidedAt: string
  recordLabel: string
  body: ApprovalBody
  countsAtDecision: Count[]
  channelCountsAtDecision: ChannelCounts
  postCountAtDecision: number
  postCountNow: number
  rejectReasonCode: string | null
  rejectReasonText: string | null
}

/** 티켓 초안에서 고칠 수 있는 칸 (1.4) */
export interface TicketEditable {
  title: string
  symptom: string
  reproHints: string
  severity: Severity
  severityReason: string
}

/** 티켓 초안에서 고칠 수 없는 칸 (1.4) */
export interface TicketLocked {
  affectedVersions: AffectedVersions
  beforeAfter: Count[]
  /** Impact처럼 기준 업데이트가 없으면 null일 수 있어 화면이 null도 견디게 둔다 */
  baseUpdate: BaseUpdate | null
  baseDateNote: string
  /** 3건까지 */
  representativePosts: Post[]
  /** 04-api 1.4에는 null 언급이 없지만 Impact에서는 null일 수 있어 화면이 null도 견디게 둔다 */
  relatedChangeItem: RelatedChangeItem | null
  clauses: ClauseRef[]
}

/** 확인 질문 초안의 빠진 정보 요약 한 줄 (1.4 QUESTION.locked.missingSummary) */
export interface MissingSummary {
  infoKey: string
  label: string
  required: number
  missing: number
}

/** 확인 질문 초안에서 고칠 수 있는 칸 (1.4) */
export interface QuestionEditable {
  body: string
}

/** 확인 질문 초안에서 고칠 수 없는 칸 (1.4) */
export interface QuestionLocked {
  missingSummary: MissingSummary[]
  clauses: ClauseRef[]
}

/** 초안 공통 칸 (1.4) */
interface DraftBase {
  id: string
  issueId: string
  status: DraftStatus
  /** true면 서술 칸이 "정정 전 기준" */
  narrativeStale: boolean
  countsVersion: string
  approval: DraftApproval | null
}

/** 개발팀 티켓 초안 (1.4) */
export interface TicketDraft extends DraftBase {
  kind: 'TICKET'
  editable: TicketEditable
  locked: TicketLocked
}

/** 확인 질문 초안 (1.4) */
export interface QuestionDraft extends DraftBase {
  kind: 'QUESTION'
  editable: QuestionEditable
  locked: QuestionLocked
}

/** GET /drafts/{draftId}. ANSWER(2순위)는 뺐다 */
export type Draft = TicketDraft | QuestionDraft

/** POST /drafts/{draftId}/decision 요청 (1.4). editable에는 고친 칸만 보낸다 */
export interface DecisionRequest {
  action: DecisionAction
  editable?: Partial<TicketEditable> | Partial<QuestionEditable>
  /** GET /drafts/{id}에서 받은 값. 현재 값과 다르면 409 COUNTS_CHANGED */
  countsVersion: string
  /** REJECT일 때 필수. 값 목록은 GET /meta의 rejectReasons */
  rejectReasonCode?: string | null
  /** 사유 코드가 OTHER일 때 필수 */
  rejectReasonText?: string | null
}

/** POST /drafts/{draftId}/decision 응답 (1.4). issueStatus는 결정 반영 뒤 다시 계산한 값 */
export interface DecisionResponse {
  draft: Draft
  issueStatus: IssueStatus
}

/* ------------------------------------------------------------------ */
/* 1.5 준비 카드                                                         */
/* ------------------------------------------------------------------ */

/** POST /updates/{updateId}/release-note/register 응답 (1.5) */
export interface RegisterReleaseNoteResponse {
  prepCardId: string
  runId: string
  /** 이미 등록이 기록된 방문자면 true */
  alreadyRegistered: boolean
}

/** 릴리스 노트의 변경 항목 (1.5 items[].changeItem). kind는 04-api에 값 목록 없음(예: EVENT) */
export interface ChangeItem {
  id: string
  kind: string
  title: string
  description: string
  synthetic: boolean
}

/** 근거 이슈 요약 (1.5 observed.issue) */
export interface ObservedIssue {
  id: string
  title: string
}

/** 지난 이슈 근거 (1.5 observed). basisType이 PAST_ISSUE일 때만 있다 */
export interface Observed {
  issue: ObservedIssue
  /** "실제 리뷰 n건" 또는 "가상 글만" */
  evidenceLabel: string
  /** null이면 "기준 업데이트 없음"이고 counts·currentCounts는 빈 배열 (0.3 Impact와 같은 규칙) */
  baseUpdate: BaseUpdate | null
  /** 근거 기준 시각의 값 */
  counts: Count[]
  /** baseUpdate를 고정한 채 방문자의 현재 소속으로 다시 센 값 */
  currentCounts: Count[]
  channelCounts: ChannelCounts
  currentChannelCounts: ChannelCounts
}

/** 연결한 지난 변경 (1.5 linkedChange) */
export interface LinkedChange {
  id: string
  kind: string
  title: string
  updateLabel: string
  synthetic: boolean
}

/** 준비 카드 항목에서 고칠 수 있는 칸 (1.5 items[].editable) */
export interface PrepCardItemEditable {
  expectedInquiries: string[]
  preCheckRequest: string
  answerTemplateKo: string
  answerTemplateJa: string
  answerTemplateJaKo: string
  watchItem: string
}

/** 준비 카드 항목의 승인·반려 기록 (1.5 approval) */
export interface PrepCardItemApproval {
  action: DecisionAction
  edited: boolean
  decidedAt: string
  /** 예: ["준비됨", "요청 기록됨"] */
  recordLabels: string[]
  body: ApprovalBody
  rejectReasonCode: string | null
  rejectReasonText: string | null
}

/** 준비 카드 항목 하나 (1.5 items[]) */
export interface PrepCardItem {
  id: string
  seq: number
  /** 04-api에 항목 상태 값 목록 없음: DraftStatus를 쓴다 */
  status: DraftStatus
  changeItem: ChangeItem
  basisType: BasisType
  basisReason: string
  /** basisType이 PAST_ISSUE가 아니면 null("지난 이슈 기록 없음") */
  observed: Observed | null
  /** PAST_ISSUE가 아니거나 관련 가능성 항목이 없으면 null("연결한 변경 없음") */
  linkedChange: LinkedChange | null
  /** MANUAL이면 연결한 변경 자리에 들어간다 */
  clauses: ClauseRef[]
  editable: PrepCardItemEditable
  approval: PrepCardItemApproval | null
}

/** 등록 전 준비 카드 (1.5 GET …/prep-card) */
export interface UnregisteredPrepCard {
  registered: false
}

/** 등록된 준비 카드 (1.5 GET …/prep-card, approve-all 응답) */
export interface RegisteredPrepCard {
  registered: true
  id: string
  updateId: string
  updateLabel: string
  status: PrepCardStatus
  basisAt: string
  synthetic: boolean
  items: PrepCardItem[]
}

/** GET /updates/{updateId}/prep-card */
export type PrepCard = UnregisteredPrepCard | RegisteredPrepCard

/** POST /prep-card-items/{itemId}/decision 요청 (1.5). countsVersion은 쓰지 않는다 */
export interface PrepCardItemDecisionRequest {
  action: DecisionAction
  editable?: Partial<PrepCardItemEditable>
  rejectReasonCode?: string | null
  rejectReasonText?: string | null
}

/** POST /prep-card-items/{itemId}/decision 응답 (1.5). cardStatus는 결정 뒤 계산한 카드 상태 */
export interface PrepCardItemDecisionResponse {
  item: PrepCardItem
  cardStatus: PrepCardStatus
}

/* ------------------------------------------------------------------ */
/* 1.6 재생                                                              */
/* ------------------------------------------------------------------ */

/** POST /pending-posts/{postId}/play 응답 (1.6) */
export interface PlayResponse {
  runId: string
  alreadyApplied: boolean
}

/** SSE run.started (1.6). steps의 값은 04-api에 목록 없음(글: TYPE 등, 준비 카드: READ_NOTE 등 본문에 예시만 있음) */
export interface RunStarted {
  runId: string
  kind: RunKind
  replay: boolean
  label: string
  steps: string[]
}

/** SSE step.completed (1.6). step은 04-api에 값 목록 없음(본문에 예시만 있음) */
export interface StepCompleted {
  seq: number
  step: string
  label: string
  status: StepStatus
  summary: string
}

/** SSE run.completed, 글 재생 (1.6). applied가 false면 이미 반영된 재생 */
export interface PostRunCompleted {
  runId: string
  applied: boolean
  affectedIssueIds: string[]
  /** applied가 false인 재생(이미 반영됐거나 되돌리기로 반영되지 않음)에서는 서버가 null을 줄 수 있다 */
  post: Post | null
}

/** SSE run.completed, 준비 카드 재생 (1.6) */
export interface PrepCardRunCompleted {
  runId: string
  applied: boolean
  prepCardId: string
}

/** SSE run.completed. 글 재생과 준비 카드 재생이 다른 모양이다 */
export type RunCompleted = PostRunCompleted | PrepCardRunCompleted

/** SSE run.failed (1.6). 서버가 재생을 끝까지 보내지 못했을 때만 온다 */
export interface RunFailed {
  runId: string
  message: string
}
