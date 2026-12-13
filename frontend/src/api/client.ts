// API 계층의 약속. 화면은 이 인터페이스만 쓰고, 구현은 둘이다.
// - http/: 실제 Spring 호출 (docs/planning/04-api.md 1부)
// - mock/: 백엔드가 없을 때 쓰는 가짜 응답
// 메서드 하나가 04-api의 엔드포인트 하나다. 2순위(1.7)는 없다.

import type {
  Draft,
  DecisionRequest,
  DecisionResponse,
  ErrorCode,
  IssueDetail,
  IssueOptions,
  IssuePostsQuery,
  ManualClause,
  Meta,
  MoveRequest,
  MoveResponse,
  PlayResponse,
  PostPage,
  PrepCard,
  PrepCardItemDecisionRequest,
  PrepCardItemDecisionResponse,
  RegisteredPrepCard,
  RegisterReleaseNoteResponse,
  RunCompleted,
  RunFailed,
  RunStarted,
  StepCompleted,
  Timeline,
} from './types'
import { ko } from '@/i18n/ko'

/** 서버에 닿지 못했을 때(응답 없음) 쓰는 코드. 04-api의 오류 코드가 아니다. */
export const NETWORK_ERROR_CODE = 'NETWORK'
/** 응답은 왔지만 0.2 형식이 아닐 때 쓰는 코드. */
export const UNKNOWN_ERROR_CODE = 'UNKNOWN'

export type ApiErrorCode =
  | ErrorCode
  | typeof NETWORK_ERROR_CODE
  | typeof UNKNOWN_ERROR_CODE

/**
 * 조회 실패 기본 문구 (기능명세서 5.6). 요청 계층은 화면 언어를 모르므로 한국어 사전 값을 넣는다.
 * 화면(ErrorNotice)은 NETWORK·UNKNOWN 코드를 보고 화면 언어의 문구로 바꿔 보여 준다.
 */
export const LOAD_FAILED_MESSAGE: string = ko['error.loadFailedMessage']

/** 모든 API 실패는 이 오류로 던진다. message는 화면에 그대로 보여 줄 수 있는 한국어 문장이다. */
export class ApiError extends Error {
  readonly status: number
  readonly code: ApiErrorCode

  constructor(status: number, code: ApiErrorCode, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

export function isApiError(error: unknown): error is ApiError {
  return error instanceof ApiError
}

/** 글 목록 페이지 쿼리 (0.1). page는 0부터, size는 1~20 */
export interface PageQuery {
  page?: number
  size?: number
}

/** 재생 스트림을 듣는 쪽 (1.6). 종료는 onCompleted, onFailed, onDisconnected 중 정확히 하나가 한 번 불린다. */
export interface RunHandlers {
  onStarted?: (event: RunStarted) => void
  onStep?: (event: StepCompleted) => void
  onCompleted: (event: RunCompleted) => void
  onFailed: (event: RunFailed) => void
  /**
   * 종료 이벤트 없이 연결이 끊겼다. 구현은 스트림을 닫은 뒤 부르고 자동으로 다시 연결하지 않는다.
   * 듣는 쪽은 타임라인을 다시 불러와 played / releaseNoteRegistered로 반영 여부를 확인한다.
   */
  onDisconnected: () => void
}

export interface ApiClient {
  // 1.1 기본 정보
  getMeta(): Promise<Meta>
  resetVisitor(): Promise<void>

  // 1.2 타임라인
  getTimeline(packageId: string): Promise<Timeline>

  // 1.3 이슈
  getIssue(issueId: string): Promise<IssueDetail>
  /** GET /issues/{id}/snapshot?at=basis. 준비 카드의 근거 이슈 화면에서만 쓴다 */
  getIssueSnapshot(issueId: string): Promise<IssueDetail>
  getIssuePosts(issueId: string, query?: IssuePostsQuery): Promise<PostPage>
  getHolds(packageId: string, query?: PageQuery): Promise<PostPage>
  getUngrouped(packageId: string, query?: PageQuery): Promise<PostPage>
  /**
   * 묶지 않은 글(NOT_GROUPED) 전부. 긴급도와 상관없이, 그 외로 닫은 글도 들어간다.
   * 계약에 없는 목록이라 가짜 응답 모드에서만 보인다. 실제 서버에서 쓰려면 04-api 변경이 먼저다.
   * 그래서 선택 메서드로 두고 http 구현은 만들지 않는다. 화면은 이 메서드가 있을 때만 탭을 그린다.
   */
  getNotGrouped?(packageId: string, query?: PageQuery): Promise<PostPage>
  getIssueOptions(packageId: string): Promise<IssueOptions>
  movePost(postId: string, request: MoveRequest): Promise<MoveResponse>
  /** clauseId의 `#`은 구현이 `%23`으로 바꿔 보낸다 */
  getClause(clauseId: string): Promise<ManualClause>

  // 1.4 초안과 승인
  getDraft(draftId: string): Promise<Draft>
  decideDraft(draftId: string, request: DecisionRequest): Promise<DecisionResponse>

  // 1.5 준비 카드
  registerReleaseNote(updateId: string): Promise<RegisterReleaseNoteResponse>
  getPrepCard(updateId: string): Promise<PrepCard>
  decidePrepCardItem(
    itemId: string,
    request: PrepCardItemDecisionRequest,
  ): Promise<PrepCardItemDecisionResponse>
  approveAllPrepCard(cardId: string): Promise<RegisteredPrepCard>

  // 1.6 재생
  playPendingPost(postId: string): Promise<PlayResponse>
  /** GET /runs/{runId}/events (SSE). 돌려주는 함수를 부르면 듣기를 멈춘다(이때는 아무 핸들러도 부르지 않는다) */
  subscribeRun(runId: string, handlers: RunHandlers): () => void
}
