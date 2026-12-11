// 화면이 쓰는 유일한 API 입구. 화면 컴포넌트는 fetch나 구현 파일을 직접 부르지 않고 이 파일만 쓴다.

import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
  type QueryClient,
} from '@tanstack/react-query'
import { isApiError, type RunHandlers } from './client'
import { api } from './index'
import { queryKeys } from './queryKeys'
import type {
  DecisionRequest,
  IssuePostsQuery,
  MoveRequest,
  PrepCardItemDecisionRequest,
  Timeline,
} from './types'

/** 대상이 없다 (04-api 0.2) */
const HTTP_NOT_FOUND = 404
/** 지금 상태와 맞지 않는다: 이미 결정됨, 등록 안 됨, 건수 바뀜 등 (04-api 0.2) */
const HTTP_CONFLICT = 409

/** 화면이 들고 있는 값이 서버와 어긋나서 난 실패인가. 이때는 다시 불러와야 한다 */
function isStaleError(error: unknown): boolean {
  return isApiError(error) && (error.status === HTTP_NOT_FOUND || error.status === HTTP_CONFLICT)
}

function invalidateKeys(
  queryClient: QueryClient,
  keys: readonly (readonly unknown[])[],
): Promise<unknown> {
  return Promise.all(keys.map((queryKey) => queryClient.invalidateQueries({ queryKey })))
}

/* ------------------------------------------------------------------ */
/* 조회 훅                                                              */
/* ------------------------------------------------------------------ */

export function useMeta() {
  return useQuery({ queryKey: queryKeys.meta, queryFn: () => api.getMeta() })
}

export function useTimeline(packageId: string) {
  return useQuery({
    queryKey: queryKeys.timeline(packageId),
    queryFn: () => api.getTimeline(packageId),
    enabled: !!packageId,
  })
}

export function useIssue(issueId: string) {
  return useQuery({
    queryKey: queryKeys.issue(issueId),
    queryFn: () => api.getIssue(issueId),
    enabled: !!issueId,
  })
}

export function useIssueSnapshot(issueId: string) {
  return useQuery({
    queryKey: queryKeys.issueSnapshot(issueId),
    queryFn: () => api.getIssueSnapshot(issueId),
    enabled: !!issueId,
  })
}

export function useIssuePosts(issueId: string, query: IssuePostsQuery = {}) {
  return useQuery({
    queryKey: queryKeys.issuePosts(issueId, query),
    queryFn: () => api.getIssuePosts(issueId, query),
    enabled: !!issueId,
    placeholderData: keepPreviousData,
  })
}

export function useHolds(packageId: string, page = 0) {
  return useQuery({
    queryKey: queryKeys.holds(packageId, page),
    queryFn: () => api.getHolds(packageId, { page }),
    enabled: !!packageId,
    placeholderData: keepPreviousData,
  })
}

export function useUngrouped(packageId: string, page = 0) {
  return useQuery({
    queryKey: queryKeys.ungrouped(packageId, page),
    queryFn: () => api.getUngrouped(packageId, { page }),
    enabled: !!packageId,
    placeholderData: keepPreviousData,
  })
}

/**
 * 지금 API 구현이 "묶지 않은 글" 목록(getNotGrouped)을 주는가.
 * 계약에 없는 목록이라 가짜 응답 모드에서만 보인다. 실제 서버에서 쓰려면 04-api 변경이 먼저다.
 */
export function supportsNotGrouped(): boolean {
  return typeof api.getNotGrouped === 'function'
}

export function useNotGrouped(packageId: string, page = 0) {
  const enabled = !!packageId && supportsNotGrouped()
  return useQuery({
    queryKey: queryKeys.notGrouped(packageId, page),
    queryFn: () => {
      const getNotGrouped = api.getNotGrouped
      if (!getNotGrouped) throw new Error('getNotGrouped is not supported')
      return getNotGrouped(packageId, { page })
    },
    enabled,
    placeholderData: keepPreviousData,
  })
}

/** "옮기기" 대화상자가 열릴 때만 불러오도록 enabled를 받는다 */
export function useIssueOptions(packageId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.issueOptions(packageId),
    queryFn: () => api.getIssueOptions(packageId),
    enabled: enabled && !!packageId,
  })
}

export function useClause(clauseId: string | null) {
  return useQuery({
    queryKey: queryKeys.clause(clauseId ?? ''),
    queryFn: () => api.getClause(clauseId as string),
    enabled: !!clauseId,
  })
}

export function useDraft(draftId: string) {
  return useQuery({
    queryKey: queryKeys.draft(draftId),
    queryFn: () => api.getDraft(draftId),
    enabled: !!draftId,
  })
}

export function usePrepCard(updateId: string) {
  return useQuery({
    queryKey: queryKeys.prepCard(updateId),
    queryFn: () => api.getPrepCard(updateId),
    enabled: !!updateId,
  })
}

/* ------------------------------------------------------------------ */
/* 무효화 도우미                                                         */
/* ------------------------------------------------------------------ */

/** 글의 소속이 바뀐 뒤: 건수와 목록, 초안, 준비 카드 근거를 다시 불러오게 한다 */
export function invalidateAfterIssuesChanged(
  queryClient: QueryClient,
  packageId: string,
  issueIds: string[],
): Promise<unknown> {
  const targets = [
    queryKeys.timeline(packageId),
    ['holds', packageId],
    ['ungrouped', packageId],
    ['not-grouped', packageId],
    queryKeys.issueOptions(packageId),
    queryKeys.drafts,
    queryKeys.prepCards,
    ...issueIds.flatMap((id) => [queryKeys.issue(id), queryKeys.issuePostsOf(id)]),
  ]
  return Promise.all(
    targets.map((queryKey) => queryClient.invalidateQueries({ queryKey })),
  )
}

/**
 * 어느 이슈가 바뀌었는지 모를 때(재생이 종료 이벤트 없이 끊겼지만 반영됨, 04-api 1.6):
 * 이 앱의 건수·목록과 모든 이슈, 초안, 준비 카드를 다시 불러오게 한다
 */
export function invalidateAfterUnknownIssuesChanged(
  queryClient: QueryClient,
  packageId: string,
): Promise<unknown> {
  return invalidateKeys(queryClient, [
    queryKeys.timeline(packageId),
    ['holds', packageId],
    ['ungrouped', packageId],
    ['not-grouped', packageId],
    queryKeys.issueOptions(packageId),
    queryKeys.issues,
    queryKeys.allIssuePosts,
    queryKeys.drafts,
    queryKeys.prepCards,
  ])
}

/** 릴리스 노트 등록 재생이 반영된 뒤: 타임라인(준비 카드 링크)과 그 카드를 다시 불러오게 한다 */
export function invalidateAfterPrepCardRegistered(
  queryClient: QueryClient,
  packageId: string,
  updateId: string,
): Promise<unknown> {
  return invalidateKeys(queryClient, [queryKeys.timeline(packageId), queryKeys.prepCard(updateId)])
}

/** 방문자 초기화 뒤: 캐시 전부를 다시 불러오게 한다 */
export function invalidateAll(queryClient: QueryClient): Promise<unknown> {
  return queryClient.invalidateQueries()
}

/* ------------------------------------------------------------------ */
/* 변경 훅                                                              */
/* ------------------------------------------------------------------ */

export function useMovePost(packageId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ postId, request }: { postId: string; request: MoveRequest }) =>
      api.movePost(postId, request),
    onSuccess: (response) =>
      invalidateAfterIssuesChanged(queryClient, packageId, response.affectedIssueIds),
    onError: (error) => {
      // 글이나 이슈가 이미 바뀌었다. 글이 어느 이슈에 있었는지 모르므로 모든 이슈를 다시 부른다.
      // 오류는 그대로 던져진다.
      if (!isStaleError(error)) return
      return invalidateKeys(queryClient, [
        queryKeys.timeline(packageId),
        ['holds', packageId],
        ['ungrouped', packageId],
        ['not-grouped', packageId],
        queryKeys.issueOptions(packageId),
        queryKeys.issues,
        queryKeys.allIssuePosts,
      ])
    },
  })
}

export interface DecideDraftVariables {
  draftId: string
  issueId: string
  request: DecisionRequest
}

export function useDecideDraft(packageId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ draftId, request }: DecideDraftVariables) =>
      api.decideDraft(draftId, request),
    onSuccess: (response, { issueId }) => {
      queryClient.setQueryData(queryKeys.draft(response.draft.id), response.draft)
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.issue(issueId) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.timeline(packageId) }),
      ])
    },
    onError: (error, { draftId, issueId }) => {
      // 건수가 바뀌었거나(409 COUNTS_CHANGED) 이미 결정됐거나(409 ALREADY_DECIDED) 없으면(404)
      // 화면이 최신 상태를 보여 줄 수 있게 다시 불러온다. 오류는 그대로 던져진다.
      if (!isStaleError(error)) return
      return invalidateKeys(queryClient, [
        queryKeys.draft(draftId),
        queryKeys.issue(issueId),
        queryKeys.issuePostsOf(issueId),
        queryKeys.timeline(packageId),
      ])
    },
  })
}

export function useDecidePrepCardItem(packageId: string, updateId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({
      itemId,
      request,
    }: {
      itemId: string
      request: PrepCardItemDecisionRequest
    }) => api.decidePrepCardItem(itemId, request),
    onSuccess: () =>
      invalidateKeys(queryClient, [queryKeys.prepCard(updateId), queryKeys.timeline(packageId)]),
    // 이미 결정됨·등록 안 됨(409)이나 없음(404)이면 카드를 다시 불러온다. 오류는 그대로 던져진다.
    onError: (error) =>
      isStaleError(error)
        ? invalidateKeys(queryClient, [queryKeys.prepCard(updateId), queryKeys.timeline(packageId)])
        : undefined,
  })
}

export function useApproveAllPrepCard(packageId: string, updateId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (cardId: string) => api.approveAllPrepCard(cardId),
    onSuccess: (card) => {
      queryClient.setQueryData(queryKeys.prepCard(updateId), card)
      return queryClient.invalidateQueries({
        queryKey: queryKeys.timeline(packageId),
      })
    },
    // 이미 결정됨·등록 안 됨(409)이나 없음(404)이면 카드를 다시 불러온다. 오류는 그대로 던져진다.
    onError: (error) =>
      isStaleError(error)
        ? invalidateKeys(queryClient, [queryKeys.prepCard(updateId), queryKeys.timeline(packageId)])
        : undefined,
  })
}

export function useResetVisitor() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => api.resetVisitor(),
    onSuccess: () => invalidateAll(queryClient),
  })
}

/* ------------------------------------------------------------------ */
/* 재생용 얇은 함수: 현재 api에 넘기기만 한다                              */
/* ------------------------------------------------------------------ */

export function playPendingPost(postId: string) {
  return api.playPendingPost(postId)
}

export function registerReleaseNote(updateId: string) {
  return api.registerReleaseNote(updateId)
}

export function subscribeRun(runId: string, handlers: RunHandlers): () => void {
  return api.subscribeRun(runId, handlers)
}

/** 캐시를 거치지 않고 새로 불러와 돌려준다 (재생이 끝난 뒤 반영 여부 확인용) */
export function fetchTimeline(
  queryClient: QueryClient,
  packageId: string,
): Promise<Timeline> {
  return queryClient.fetchQuery({
    queryKey: queryKeys.timeline(packageId),
    queryFn: () => api.getTimeline(packageId),
    staleTime: 0,
  })
}
