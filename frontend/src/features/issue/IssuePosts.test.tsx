import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import type { ReactNode } from 'react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { setApiForTest } from '@/api'
import type { IssuePostsQuery, PostPage } from '@/api/types'
import { createMockApi } from '@/api/mock/mockApi'
import { createMemoryStorage } from '@/test/renderApp'
import { IssuePosts } from './IssuePosts'

/** 가짜 서버는 UUID 형식의 방문자 ID만 받는다 */
const VISITOR_ID = '00000000-0000-4000-8000-0000000000b1'
/** 02-functional-spec 5.3 7번, 04-api 0.1 */
const PAGE_SIZE = 20

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
})

/** hang(issueId, query)가 true인 요청은 끝나지 않게 한다 */
function setup(hang: (issueId: string, query?: IssuePostsQuery) => boolean = () => false) {
  const mock = createMockApi({
    latencyMs: 0,
    stepGapMs: 0,
    storage: createMemoryStorage(),
    getVisitorId: () => VISITOR_ID,
  })
  const original = mock.getIssuePosts.bind(mock)
  const spy = vi.fn((issueId: string, query?: IssuePostsQuery): Promise<PostPage> =>
    hang(issueId, query) ? new Promise<PostPage>(() => {}) : original(issueId, query),
  )
  restore = setApiForTest({ ...mock, getIssuePosts: spy })
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const wrap = (node: ReactNode) => (
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>{node}</MemoryRouter>
    </QueryClientProvider>
  )
  const posts = (issueId: string, missingInfoKey: string | null = null) => (
    <IssuePosts
      issueId={issueId}
      missingInfoKey={missingInfoKey}
      missingLabel={missingInfoKey ? '기기 정보' : null}
      onClearFilter={() => {}}
    />
  )
  return { spy, wrap, posts }
}

describe('묶인 글 목록', () => {
  it('20건씩 요청하고 ISS-001의 14건을 첫 쪽에 모두 보여 준다', async () => {
    const { spy, wrap, posts } = setup()
    render(wrap(posts('ISS-001')))
    expect(await screen.findByRole('heading', { name: '묶인 글 14건' })).toBeInTheDocument()
    for (const call of spy.mock.calls) {
      expect(call[1]?.size ?? PAGE_SIZE).toBe(PAGE_SIZE)
    }
    expect(screen.getByText('1–14 / 전체 14건')).toBeInTheDocument()
  })

  it('다른 이슈로 바꾸면 앞 이슈의 건수와 글을 보여 주지 않는다', async () => {
    const { wrap, posts } = setup((issueId, query) => issueId === 'ISS-001' && !query?.missingInfoKey)
    const { rerender } = render(wrap(posts('ISS-002')))
    expect(await screen.findByRole('heading', { name: '묶인 글 7건' })).toBeInTheDocument()
    rerender(wrap(posts('ISS-001')))
    expect(screen.queryByRole('heading', { name: '묶인 글 7건' })).toBeNull()
    expect(screen.getByRole('heading', { name: '묶인 글' })).toBeInTheDocument()
  })

  it('같은 이슈에서 필터를 걸면 필터 없는 건수를 필터 안내와 함께 보여 주지 않는다', async () => {
    const { wrap, posts } = setup((_, query) => !!query?.missingInfoKey)
    const { rerender } = render(wrap(posts('ISS-001')))
    expect(await screen.findByRole('heading', { name: '묶인 글 14건' })).toBeInTheDocument()
    rerender(wrap(posts('ISS-001', 'DEVICE')))
    expect(screen.queryByRole('heading', { name: '묶인 글 14건' })).toBeNull()
  })
})
