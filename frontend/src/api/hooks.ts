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

/** 승인 때 건수가 바뀐 경우의 오류 코드 (04-api 0.2) */
const COUNTS_CHANGED = 'COUNTS_CHANGED'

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
    queryKeys.issueOptions(packageId),
    queryKeys.drafts,
    queryKeys.prepCards,
    ...issueIds.flatMap((id) => [queryKeys.issue(id), queryKeys.issuePostsOf(id)]),
  ]
  return Promise.all(
    targets.map((queryKey) => queryClient.invalidateQueries({ queryKey })),
  )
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
      // 건수가 바뀌었으면 화면이 안내를 띄울 수 있게 새 값을 다시 불러온다. 오류는 그대로 던져진다.
      if (isApiError(error) && error.code === COUNTS_CHANGED) {
        return Promise.all([
          queryClient.invalidateQueries({ queryKey: queryKeys.draft(draftId) }),
          queryClient.invalidateQueries({ queryKey: queryKeys.issue(issueId) }),
          queryClient.invalidateQueries({ queryKey: queryKeys.issuePostsOf(issueId) }),
          queryClient.invalidateQueries({ queryKey: queryKeys.timeline(packageId) }),
        ])
      }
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
      Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.prepCard(updateId) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.timeline(packageId) }),
      ]),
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
