import type { IssuePostsQuery } from './types'

export const queryKeys = {
  meta: ['meta'] as const,
  timeline: (packageId: string) => ['timeline', packageId] as const,
  /** 모든 이슈 상세의 앞머리 */
  issues: ['issue'] as const,
  issue: (id: string) => ['issue', id] as const,
  issueSnapshot: (id: string) => ['issue-snapshot', id] as const,
  /** 모든 이슈 글 목록의 앞머리 */
  allIssuePosts: ['issue-posts'] as const,
  /** 앞머리 ['issue-posts', id]로 한 이슈의 모든 페이지를 무효화할 수 있다 */
  issuePostsOf: (id: string) => ['issue-posts', id] as const,
  issuePosts: (id: string, query: IssuePostsQuery = {}) =>
    ['issue-posts', id, query] as const,
  holds: (packageId: string, page = 0) =>
    ['holds', packageId, page] as const,
  ungrouped: (packageId: string, page = 0) =>
    ['ungrouped', packageId, page] as const,
  /** 묶지 않은 글 전부. 가짜 응답 모드에서만 쓴다(ApiClient.getNotGrouped) */
  notGrouped: (packageId: string, page = 0) =>
    ['not-grouped', packageId, page] as const,
  issueOptions: (packageId: string) => ['issue-options', packageId] as const,
  clause: (id: string) => ['clause', id] as const,
  /** 모든 초안의 앞머리 */
  drafts: ['drafts'] as const,
  draft: (id: string) => ['drafts', id] as const,
  /** 모든 준비 카드의 앞머리 */
  prepCards: ['prep-cards'] as const,
  prepCard: (updateId: string) => ['prep-cards', updateId] as const,
}
