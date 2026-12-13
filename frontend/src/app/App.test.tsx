import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ko } from '@/i18n'
import { ApiError, type ApiClient } from '@/api/client'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { renderApp } from '@/test/renderApp'
import { SLOW_FETCH_MS } from './useServerWakeNotice'

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
  vi.useRealTimers()
})

const menuLink = (name: string) =>
  within(screen.getByRole('navigation', { name: '메뉴' })).getByRole('link', { name: new RegExp(`^${name}`) })

function open(path: string, override?: (api: ApiClient) => ApiClient) {
  const result = renderApp(path, override)
  restore = result.restore
  return result
}

describe('메뉴 단과 틀', () => {
  it('안내 문구, 데모 기준일, 가짜 응답 모드, 앱 선택', async () => {
    open(`/apps/${PACKAGE_ID}`)
    expect(await screen.findByText(/앱 리뷰만 실제 데이터이고/)).toBeInTheDocument()
    expect(screen.getByText(/데모 기준일 \d{4}-\d{2}-\d{2}/)).toBeInTheDocument()
    expect(screen.getByText(/가짜 응답 모드/)).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: '앱 선택' })).toHaveDisplayValue('리블리 아일랜드')
    expect(screen.getByText('업데이트 운영 에이전트')).toBeInTheDocument()
  })

  it('"/"는 첫 앱의 이슈 목록 화면으로 간다', async () => {
    open('/')
    expect(await screen.findByRole('heading', { level: 1, name: '이슈' })).toBeInTheDocument()
    expect(await screen.findByRole('article', { name: '업데이트 3.1.0' })).toBeInTheDocument()
    expect(menuLink('이슈')).toHaveAttribute('aria-current', 'page')
  })

  it('메뉴 행 네 개와 지금 화면 표시, 보류함 아래 서버 건수', async () => {
    open(`/apps/${PACKAGE_ID}/ungrouped`)
    const nav = screen.getByRole('navigation', { name: '메뉴' })
    const links = within(nav).getAllByRole('link')
    expect(links.map((l) => l.textContent?.replace(/리뷰.*$/, ''))).toEqual([
      '이슈',
      '보류함',
      '준비 카드',
      '새 글 넣기',
    ])
    expect(links[0]).toHaveAttribute('href', `/apps/${PACKAGE_ID}`)
    expect(links[1]).toHaveAttribute('href', `/apps/${PACKAGE_ID}/holds`)
    expect(links[2]).toHaveAttribute('href', `/apps/${PACKAGE_ID}/prep-cards`)
    expect(links[3]).toHaveAttribute('href', `/apps/${PACKAGE_ID}/replay`)
    // 보류함 메뉴는 보류·긴급 높음(묶이지 않음) 두 경로 모두에서 켜진다
    expect(links[1]).toHaveAttribute('aria-current', 'page')
    expect(links[0]).not.toHaveAttribute('aria-current')
    await waitFor(() => expect(links[1]).toHaveTextContent(/^보류함리뷰 \d+ · 문의 \d+$/))
  })

  it('이슈 행을 누르면 그 이슈 화면으로 가고 메뉴의 "이슈"가 켜진 채 제목이 보인다', async () => {
    open(`/apps/${PACKAGE_ID}`)
    const row = await screen.findByRole('link', { name: /타이틀 복귀 오류/ })
    fireEvent.click(row)
    expect(await screen.findByRole('heading', { level: 1, name: '타이틀 복귀 오류' })).toBeInTheDocument()
    expect(menuLink('이슈')).toHaveAttribute('aria-current', 'page')
  })

  it('경로가 바뀌면 화면 제목(h1)에 초점이 간다', async () => {
    open(`/apps/${PACKAGE_ID}`)
    await screen.findByRole('article', { name: '업데이트 3.1.0' })
    fireEvent.click(menuLink('준비 카드'))
    const title = await screen.findByRole('heading', { level: 1, name: '준비 카드' })
    await waitFor(() => expect(document.activeElement).toBe(title))
    expect(screen.getByRole('main')).toBeInTheDocument()
  })

  it('제목이 불러온 뒤에 생기는 화면(이슈 상세)도 제목이 그려지면 그 제목에 초점이 간다', async () => {
    let releaseIssue: () => void = () => {}
    const issueGate = new Promise<void>((resolve) => {
      releaseIssue = resolve
    })
    open(`/apps/${PACKAGE_ID}`, (api) => ({
      ...api,
      getIssue: async (issueId) => {
        await issueGate
        return api.getIssue(issueId)
      },
    }))
    fireEvent.click(await screen.findByRole('link', { name: /타이틀 복귀 오류/ }))
    // 불러오는 동안은 본문(main)에 초점
    await waitFor(() => expect(document.activeElement).toBe(screen.getByRole('main')))
    releaseIssue()
    const title = await screen.findByRole('heading', { level: 1, name: '타이틀 복귀 오류' })
    await waitFor(() => expect(document.activeElement).toBe(title))
  })

  it('처음으로 되돌리기는 확인 창 뒤에 실행된다', async () => {
    const resetVisitor = vi.fn().mockResolvedValue(undefined)
    open(`/apps/${PACKAGE_ID}/holds`, (api) => ({ ...api, resetVisitor }))
    fireEvent.click(await screen.findByRole('button', { name: '처음으로 되돌리기' }))
    expect(resetVisitor).not.toHaveBeenCalled()
    const dialog = screen.getByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: '되돌리기' }))
    await waitFor(() => expect(resetVisitor).toHaveBeenCalledTimes(1))
    await waitFor(() => expect(screen.getByRole('heading', { level: 1, name: '이슈' })).toBeInTheDocument())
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
    expect(screen.queryByText(ko['nav.wakeNotice'])).toBeNull()
    await act(async () => {
      vi.advanceTimersByTime(SLOW_FETCH_MS + 10)
    })
    expect(screen.getByText(ko['nav.wakeNotice'])).toBeInTheDocument()
  })

  it('깨우는 중 안내는 처음부터 DOM에 있는 role="status" 영역 안에 글자로 들어간다', async () => {
    vi.useFakeTimers()
    open(`/apps/${PACKAGE_ID}`, (api) => ({ ...api, getMeta: () => new Promise(() => {}) }))
    const status = screen.getByTestId('wake-notice')
    expect(status).toHaveAttribute('role', 'status')
    expect(status).toHaveAttribute('aria-live', 'polite')
    expect(status).toBeEmptyDOMElement()
    await act(async () => {
      vi.advanceTimersByTime(SLOW_FETCH_MS + 10)
    })
    expect(screen.getByTestId('wake-notice')).toBe(status)
    expect(status).toHaveTextContent(ko['nav.wakeNotice'])
  })
})

describe('위쪽 안내 문구 (NFR-02)', () => {
  it('meta를 기다리는 중에도 기본 안내 문구를 보여 준다', () => {
    open(`/apps/${PACKAGE_ID}`, (api) => ({ ...api, getMeta: () => new Promise(() => {}) }))
    expect(screen.getByText(ko['common.defaultBanner'])).toBeInTheDocument()
  })

  it('meta가 실패해도 기본 안내 문구를 보여 준다', async () => {
    open(`/apps/${PACKAGE_ID}`, (api) => ({ ...api, getMeta: () => Promise.reject(new Error('x')) }))
    await screen.findAllByRole('alert')
    expect(screen.getByText(ko['common.defaultBanner'])).toBeInTheDocument()
  })

  it('meta가 오면 서버 문장을 쓴다', async () => {
    const SERVER_BANNER = '서버가 보낸 안내 문구'
    open(`/apps/${PACKAGE_ID}`, (api) => ({
      ...api,
      getMeta: async () => ({ ...(await api.getMeta()), banner: SERVER_BANNER }),
    }))
    expect(await screen.findByText(SERVER_BANNER)).toBeInTheDocument()
    expect(screen.queryByText(ko['common.defaultBanner'])).toBeNull()
  })

  it('"/"에서 meta를 기다리는 중에도 안내 문구가 있다', () => {
    open('/', (api) => ({ ...api, getMeta: () => new Promise(() => {}) }))
    expect(screen.getByText(ko['common.defaultBanner'])).toBeInTheDocument()
  })

  it('"/"에서 meta가 실패해도 안내 문구가 있다', async () => {
    open('/', (api) => ({ ...api, getMeta: () => Promise.reject(new Error('x')) }))
    await screen.findByRole('alert')
    expect(screen.getByText(ko['common.defaultBanner'])).toBeInTheDocument()
  })
})

describe('처음으로 되돌리기 요청 중', () => {
  function deferred() {
    let resolve!: () => void
    let reject!: (error: unknown) => void
    const promise = new Promise<void>((res, rej) => {
      resolve = res
      reject = rej
    })
    return { promise, resolve, reject }
  }

  it('창을 닫을 수 없고, 성공하면 처음 화면으로 간다', async () => {
    const pending = deferred()
    const resetVisitor = vi.fn(() => pending.promise)
    open(`/apps/${PACKAGE_ID}/holds`, (api) => ({ ...api, resetVisitor }))
    fireEvent.click(await screen.findByRole('button', { name: '처음으로 되돌리기' }))
    const dialog = screen.getByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: '되돌리기' }))
    await waitFor(() => expect(resetVisitor).toHaveBeenCalledTimes(1))

    expect(await within(dialog).findByRole('button', { name: '되돌리는 중…' })).toBeDisabled()
    expect(within(dialog).getByRole('button', { name: '취소' })).toBeDisabled()
    fireEvent.keyDown(document, { key: 'Escape' })
    fireEvent.click(screen.getByTestId('modal-backdrop'))
    fireEvent.click(within(dialog).getByRole('button', { name: '닫기' }))
    expect(screen.getByRole('dialog')).toBeInTheDocument()

    await act(async () => {
      pending.resolve()
    })
    await waitFor(() => expect(screen.getByRole('heading', { level: 1, name: '이슈' })).toBeInTheDocument())
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('실패하면 창 안에 오류를 보이고 다시 시도할 수 있다', async () => {
    const resetVisitor = vi
      .fn()
      .mockRejectedValueOnce(new ApiError(500, 'INTERNAL_ERROR', '되돌리지 못했습니다.'))
      .mockResolvedValueOnce(undefined)
    open(`/apps/${PACKAGE_ID}/holds`, (api) => ({ ...api, resetVisitor }))
    fireEvent.click(await screen.findByRole('button', { name: '처음으로 되돌리기' }))
    const dialog = screen.getByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: '되돌리기' }))
    expect(await within(dialog).findByText('되돌리지 못했습니다.')).toBeInTheDocument()
    const retry = within(dialog).getByRole('button', { name: '되돌리기' })
    expect(retry).toBeEnabled()
    fireEvent.click(retry)
    await waitFor(() => expect(resetVisitor).toHaveBeenCalledTimes(2))
    await waitFor(() => expect(screen.getByRole('heading', { level: 1, name: '이슈' })).toBeInTheDocument())
    expect(screen.queryByRole('dialog')).toBeNull()
  })
})
