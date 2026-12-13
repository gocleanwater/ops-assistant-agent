import { QueryClient, QueryClientProvider, useMutation, useQuery } from '@tanstack/react-query'
import { act, renderHook } from '@testing-library/react'
import type { ReactNode } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { SLOW_FETCH_MS, useServerWakeNotice } from './useServerWakeNotice'

describe('useServerWakeNotice (NFR-09)', () => {
  let wrapper: ({ children }: { children: ReactNode }) => ReactNode

  beforeEach(() => {
    vi.useFakeTimers()
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    wrapper = ({ children }) => (
      <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    )
  })
  afterEach(() => vi.useRealTimers())

  it('조회가 5초 넘게 끝나지 않으면 true', async () => {
    const { result } = renderHook(
      () => {
        useQuery({ queryKey: ['slow'], queryFn: () => new Promise(() => {}) })
        return useServerWakeNotice()
      },
      { wrapper },
    )
    expect(result.current).toBe(false)
    await act(async () => {
      vi.advanceTimersByTime(SLOW_FETCH_MS + 10)
    })
    expect(result.current).toBe(true)
  })

  it('변경 요청이 5초 넘게 끝나지 않아도 true, 끝나면 false', async () => {
    let finish!: () => void
    const { result } = renderHook(
      () => ({
        mutation: useMutation({
          mutationFn: () => new Promise<void>((resolve) => (finish = resolve)),
        }),
        slow: useServerWakeNotice(),
      }),
      { wrapper },
    )
    act(() => result.current.mutation.mutate())
    // 변경 요청 시작 알림(react-query의 setTimeout(0))을 먼저 반영한다
    await act(async () => {
      vi.advanceTimersByTime(0)
    })
    expect(result.current.mutation.isPending).toBe(true)
    await act(async () => {
      vi.advanceTimersByTime(SLOW_FETCH_MS - 10)
    })
    expect(result.current.slow).toBe(false)
    await act(async () => {
      vi.advanceTimersByTime(20)
    })
    expect(result.current.slow).toBe(true)
    await act(async () => {
      finish()
    })
    await act(async () => {
      vi.advanceTimersByTime(0)
    })
    expect(result.current.mutation.isPending).toBe(false)
    expect(result.current.slow).toBe(false)
  })
})
