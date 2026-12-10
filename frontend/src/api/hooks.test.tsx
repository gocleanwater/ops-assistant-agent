import { QueryClientProvider } from '@tanstack/react-query'
import { act, renderHook, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, type ApiClient } from './client'
import {
  useDecideDraft,
  useDraft,
  useHolds,
  useIssue,
  useMeta,
  useMovePost,
  useResetVisitor,
  useTimeline,
} from './hooks'
import { setApiForTest } from './index'
import { createQueryClient } from './queryClient'
import type { Draft, IssueDetail, MoveResponse, Timeline } from './types'

vi.mock('./mock/mockApi', () => ({ createMockApi: () => ({}) }))
vi.mock('./http/httpApi', () => ({ createHttpApi: () => ({}) }))

const PACKAGE_ID = 'pkg.demo'

function makeApi(): { [K in keyof ApiClient]: ReturnType<typeof vi.fn> } {
  return {
    getMeta: vi.fn().mockResolvedValue({ apps: [] }),
    resetVisitor: vi.fn().mockResolvedValue(undefined),
    getTimeline: vi.fn().mockResolvedValue({ packageId: PACKAGE_ID } as Timeline),
    getIssue: vi.fn().mockImplementation(async (id: string) => ({ id }) as IssueDetail),
    getIssueSnapshot: vi.fn(),
    getIssuePosts: vi.fn().mockResolvedValue({ items: [], page: 0, size: 10, total: 0 }),
    getHolds: vi.fn().mockResolvedValue({ items: [], page: 0, size: 10, total: 0 }),
    getUngrouped: vi.fn().mockResolvedValue({ items: [], page: 0, size: 10, total: 0 }),
    getIssueOptions: vi.fn().mockResolvedValue({ items: [] }),
    movePost: vi.fn(),
    getClause: vi.fn(),
    getDraft: vi.fn().mockResolvedValue({ id: 'd1', issueId: 'i1' } as Draft),
    decideDraft: vi.fn(),
    registerReleaseNote: vi.fn(),
    getPrepCard: vi.fn().mockResolvedValue({ registered: false }),
    decidePrepCardItem: vi.fn(),
    approveAllPrepCard: vi.fn(),
    playPendingPost: vi.fn(),
    subscribeRun: vi.fn(),
  }
}

describe('API 훅', () => {
  let fake: ReturnType<typeof makeApi>
  let restore: () => void
  let wrapper: ({ children }: { children: ReactNode }) => ReactNode

  beforeEach(() => {
    fake = makeApi()
    restore = setApiForTest(fake as unknown as ApiClient)
    const queryClient = createQueryClient()
    wrapper = ({ children }) => (
      <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    )
  })
  afterEach(() => restore())

  it('조회 훅은 현재 api를 부른다', async () => {
    const { result } = renderHook(
      () => ({ meta: useMeta(), holds: useHolds(PACKAGE_ID, 2), issue: useIssue('i1') }),
      { wrapper },
    )
    await waitFor(() => expect(result.current.issue.isSuccess).toBe(true))
    await waitFor(() => expect(result.current.holds.isSuccess).toBe(true))
    expect(fake.getMeta).toHaveBeenCalledTimes(1)
    expect(fake.getHolds).toHaveBeenCalledWith(PACKAGE_ID, { page: 2 })
    expect(fake.getIssue).toHaveBeenCalledWith('i1')
  })

  it('id가 비면 부르지 않는다', () => {
    renderHook(() => useIssue(''), { wrapper })
    expect(fake.getIssue).not.toHaveBeenCalled()
  })

  it('useMovePost 성공 뒤 타임라인과 영향받은 이슈를 다시 부른다', async () => {
    fake.movePost.mockResolvedValue({
      affectedIssueIds: ['i1', 'i2'],
    } as MoveResponse)
    const { result } = renderHook(
      () => ({
        timeline: useTimeline(PACKAGE_ID),
        issue: useIssue('i1'),
        move: useMovePost(PACKAGE_ID),
      }),
      { wrapper },
    )
    await waitFor(() => expect(result.current.issue.isSuccess).toBe(true))
    await waitFor(() => expect(result.current.timeline.isSuccess).toBe(true))
    await act(() =>
      result.current.move.mutateAsync({ postId: 'p1', request: { target: 'OTHER' } }),
    )
    await waitFor(() => expect(fake.getTimeline).toHaveBeenCalledTimes(2))
    await waitFor(() => expect(fake.getIssue).toHaveBeenCalledTimes(2))
  })

  it('useDecideDraft는 409 COUNTS_CHANGED 뒤 초안을 다시 부르고 오류를 던진다', async () => {
    const error = new ApiError(409, 'COUNTS_CHANGED', '건수가 바뀌었습니다.')
    fake.decideDraft.mockRejectedValue(error)
    const { result } = renderHook(
      () => ({ draft: useDraft('d1'), decide: useDecideDraft(PACKAGE_ID) }),
      { wrapper },
    )
    await waitFor(() => expect(result.current.draft.isSuccess).toBe(true))
    await act(async () => {
      await expect(
        result.current.decide.mutateAsync({
          draftId: 'd1',
          issueId: 'i1',
          request: { action: 'APPROVE', countsVersion: 'v1' },
        }),
      ).rejects.toBe(error)
    })
    await waitFor(() => expect(fake.getDraft).toHaveBeenCalledTimes(2))
  })

  it('useResetVisitor 성공 뒤 활성 조회를 전부 다시 부른다', async () => {
    const { result } = renderHook(
      () => ({ meta: useMeta(), timeline: useTimeline(PACKAGE_ID), reset: useResetVisitor() }),
      { wrapper },
    )
    await waitFor(() => expect(result.current.meta.isSuccess).toBe(true))
    await waitFor(() => expect(result.current.timeline.isSuccess).toBe(true))
    await act(() => result.current.reset.mutateAsync())
    await waitFor(() => expect(fake.getMeta).toHaveBeenCalledTimes(2))
    await waitFor(() => expect(fake.getTimeline).toHaveBeenCalledTimes(2))
  })
})
