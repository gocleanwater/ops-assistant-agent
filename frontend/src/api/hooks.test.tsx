import { QueryClientProvider, type QueryClient } from '@tanstack/react-query'
import { act, renderHook, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, type ApiClient } from './client'
import {
  useApproveAllPrepCard,
  useDecideDraft,
  useDecidePrepCardItem,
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
    getNotGrouped: vi.fn().mockResolvedValue({ items: [], page: 0, size: 10, total: 0 }),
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
  let queryClient: QueryClient

  beforeEach(() => {
    fake = makeApi()
    restore = setApiForTest(fake as unknown as ApiClient)
    queryClient = createQueryClient()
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

  it('useMovePost 성공 뒤 묶지 않은 글 목록도 무효화한다', async () => {
    fake.movePost.mockResolvedValue({ affectedIssueIds: [] } as unknown as MoveResponse)
    const spy = vi.spyOn(queryClient, 'invalidateQueries')
    const { result } = renderHook(() => useMovePost(PACKAGE_ID), { wrapper })
    await act(() =>
      result.current.mutateAsync({ postId: 'p1', request: { target: 'OTHER' } }),
    )
    const keys = spy.mock.calls.map(
      (call) => (call[0] as { queryKey?: unknown } | undefined)?.queryKey,
    )
    expect(keys).toContainEqual(['not-grouped', PACKAGE_ID])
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

  describe('실패 뒤 다시 불러오기', () => {
    /** invalidateQueries가 받은 queryKey 목록 */
    function invalidatedKeys(spy: { mock: { calls: unknown[][] } }): unknown[] {
      return spy.mock.calls.map((call) => (call[0] as { queryKey?: unknown } | undefined)?.queryKey)
    }

    const MOVE_STALE_KEYS = [
      ['timeline', PACKAGE_ID],
      ['holds', PACKAGE_ID],
      ['ungrouped', PACKAGE_ID],
      ['not-grouped', PACKAGE_ID],
      ['issue-options', PACKAGE_ID],
      ['issue'],
      ['issue-posts'],
    ]

    it.each([
      [404, 'NOT_FOUND'],
      [409, 'INVALID_MOVE'],
    ] as const)('useMovePost %i 뒤 목록·건수와 모든 이슈를 무효화하고 오류를 던진다', async (status, code) => {
      const error = new ApiError(status, code, '옮기지 못했습니다.')
      fake.movePost.mockRejectedValue(error)
      const spy = vi.spyOn(queryClient, 'invalidateQueries')
      const { result } = renderHook(() => useMovePost(PACKAGE_ID), { wrapper })
      await act(async () => {
        await expect(
          result.current.mutateAsync({ postId: 'p1', request: { target: 'OTHER' } }),
        ).rejects.toBe(error)
      })
      const keys = invalidatedKeys(spy)
      for (const key of MOVE_STALE_KEYS) expect(keys).toContainEqual(key)
    })

    it('useMovePost 그 밖의 실패(500)는 무효화하지 않는다', async () => {
      fake.movePost.mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', '오류'))
      const spy = vi.spyOn(queryClient, 'invalidateQueries')
      const { result } = renderHook(() => useMovePost(PACKAGE_ID), { wrapper })
      await act(async () => {
        await expect(
          result.current.mutateAsync({ postId: 'p1', request: { target: 'OTHER' } }),
        ).rejects.toBeInstanceOf(ApiError)
      })
      expect(spy).not.toHaveBeenCalled()
    })

    it.each([
      [409, 'ALREADY_DECIDED'],
      [404, 'NOT_FOUND'],
    ] as const)('useDecideDraft %i %s 뒤 초안·이슈·글 목록·타임라인을 무효화한다', async (status, code) => {
      const error = new ApiError(status, code, '실패')
      fake.decideDraft.mockRejectedValue(error)
      const spy = vi.spyOn(queryClient, 'invalidateQueries')
      const { result } = renderHook(() => useDecideDraft(PACKAGE_ID), { wrapper })
      await act(async () => {
        await expect(
          result.current.mutateAsync({
            draftId: 'd1',
            issueId: 'i1',
            request: { action: 'APPROVE', countsVersion: 'v1' },
          }),
        ).rejects.toBe(error)
      })
      const keys = invalidatedKeys(spy)
      expect(keys).toContainEqual(['drafts', 'd1'])
      expect(keys).toContainEqual(['issue', 'i1'])
      expect(keys).toContainEqual(['issue-posts', 'i1'])
      expect(keys).toContainEqual(['timeline', PACKAGE_ID])
    })

    it.each([
      [409, 'ALREADY_DECIDED'],
      [409, 'NOT_REGISTERED'],
      [404, 'NOT_FOUND'],
    ] as const)('useDecidePrepCardItem %i %s 뒤 준비 카드와 타임라인을 무효화한다', async (status, code) => {
      const error = new ApiError(status, code, '실패')
      fake.decidePrepCardItem.mockRejectedValue(error)
      const spy = vi.spyOn(queryClient, 'invalidateQueries')
      const { result } = renderHook(() => useDecidePrepCardItem(PACKAGE_ID, 'u1'), { wrapper })
      await act(async () => {
        await expect(
          result.current.mutateAsync({ itemId: 'it1', request: { action: 'APPROVE' } }),
        ).rejects.toBe(error)
      })
      const keys = invalidatedKeys(spy)
      expect(keys).toContainEqual(['prep-cards', 'u1'])
      expect(keys).toContainEqual(['timeline', PACKAGE_ID])
    })

    it.each([
      [409, 'ALREADY_DECIDED'],
      [409, 'NOT_REGISTERED'],
      [404, 'NOT_FOUND'],
    ] as const)('useApproveAllPrepCard %i %s 뒤 준비 카드와 타임라인을 무효화한다', async (status, code) => {
      const error = new ApiError(status, code, '실패')
      fake.approveAllPrepCard.mockRejectedValue(error)
      const spy = vi.spyOn(queryClient, 'invalidateQueries')
      const { result } = renderHook(() => useApproveAllPrepCard(PACKAGE_ID, 'u1'), { wrapper })
      await act(async () => {
        await expect(result.current.mutateAsync('card1')).rejects.toBe(error)
      })
      const keys = invalidatedKeys(spy)
      expect(keys).toContainEqual(['prep-cards', 'u1'])
      expect(keys).toContainEqual(['timeline', PACKAGE_ID])
    })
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
