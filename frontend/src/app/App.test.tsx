import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ApiClient } from '@/api/client'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { renderApp } from '@/test/renderApp'
import { SLOW_FETCH_MS } from './useServerWakeNotice'
import { WAKE_NOTICE } from './TopBar'

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
  vi.useRealTimers()
})

function open(path: string, override?: (api: ApiClient) => ApiClient) {
  const result = renderApp(path, override)
  restore = result.restore
  return result
}

describe('위쪽 띠와 틀', () => {
  it('안내 문구, 데모 기준일, 가짜 응답 모드, 앱 선택', async () => {
    open(`/apps/${PACKAGE_ID}`)
    expect(await screen.findByText(/앱 리뷰만 실제 데이터이고/)).toBeInTheDocument()
    expect(screen.getByText(/데모 기준일 \d{4}-\d{2}-\d{2}/)).toBeInTheDocument()
    expect(screen.getByText(/가짜 응답 모드/)).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: '앱 선택' })).toHaveDisplayValue('리블리 아일랜드')
    expect(screen.getByText('업데이트 운영 에이전트')).toBeInTheDocument()
  })

  it('"/"는 첫 앱으로 이동하고 가운데·오른쪽은 자리 표시', async () => {
    open('/')
    expect(await screen.findByText('이슈를 고르면 여기에 상세가 보입니다')).toBeInTheDocument()
    expect(screen.getByRole('region', { name: '이슈 상세' })).toBeInTheDocument()
  })

  it('이슈 카드를 누르면 그 이슈 경로로 가고 강조된다', async () => {
    open(`/apps/${PACKAGE_ID}`)
    const card = await screen.findByRole('link', { name: /타이틀 복귀 오류/ })
    fireEvent.click(card)
    await waitFor(() =>
      expect(screen.getByRole('link', { name: /타이틀 복귀 오류/ })).toHaveAttribute('aria-current', 'page'),
    )
    expect(screen.getByText('이슈 상세가 여기에 보입니다')).toBeInTheDocument()
  })

  it('처음으로 되돌리기는 확인 창 뒤에 실행된다', async () => {
    const resetVisitor = vi.fn().mockResolvedValue(undefined)
    open(`/apps/${PACKAGE_ID}/holds`, (api) => ({ ...api, resetVisitor }))
    fireEvent.click(await screen.findByRole('button', { name: '처음으로 되돌리기' }))
    expect(resetVisitor).not.toHaveBeenCalled()
    const dialog = screen.getByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: '되돌리기' }))
    await waitFor(() => expect(resetVisitor).toHaveBeenCalledTimes(1))
    await waitFor(() => expect(screen.getByText('이슈를 고르면 여기에 상세가 보입니다')).toBeInTheDocument())
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('취소하면 실행하지 않는다', async () => {
    const resetVisitor = vi.fn().mockResolvedValue(undefined)
    open(`/apps/${PACKAGE_ID}`, (api) => ({ ...api, resetVisitor }))
    fireEvent.click(await screen.findByRole('button', { name: '처음으로 되돌리기' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '취소' }))
    expect(resetVisitor).not.toHaveBeenCalled()
  })

  it('meta를 못 불러오면 오류 안내', async () => {
    open(`/apps/${PACKAGE_ID}`, (api) => ({ ...api, getMeta: () => Promise.reject(new Error('x')) }))
    const alerts = await screen.findAllByRole('alert')
    expect(alerts[0]).toHaveTextContent('불러오지 못했습니다. 다시 시도해 주세요.')
  })

  it('조회가 5초 넘게 끝나지 않으면 서버 깨우는 중 안내', async () => {
    vi.useFakeTimers()
    open(`/apps/${PACKAGE_ID}`, (api) => ({ ...api, getMeta: () => new Promise(() => {}) }))
    expect(screen.queryByText(WAKE_NOTICE)).toBeNull()
    await act(async () => {
      vi.advanceTimersByTime(SLOW_FETCH_MS + 10)
    })
    expect(screen.getByText(WAKE_NOTICE)).toBeInTheDocument()
  })
})
