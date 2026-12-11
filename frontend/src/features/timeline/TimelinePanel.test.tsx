import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { renderApp } from '@/test/renderApp'

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
})

function open(path = `/apps/${PACKAGE_ID}`, override?: Parameters<typeof renderApp>[1]) {
  const result = renderApp(path, override)
  restore = result.restore
  return result
}

async function findUpdate(label: string) {
  return screen.findByRole('article', { name: `업데이트 ${label}` })
}

describe('타임라인 (SC-1)', () => {
  it('3.1.0 아래에 타이틀 복귀 오류 카드', async () => {
    open()
    const update = await findUpdate('3.1.0')
    expect(within(update).getByRole('link', { name: /타이틀 복귀 오류/ })).toBeInTheDocument()
  })

  it('카드에 JP 전후 건수와 증가, 문의 건수', async () => {
    open()
    const update = await findUpdate('3.1.0')
    const card = within(update).getByRole('link', { name: /타이틀 복귀 오류/ })
    const lines = within(card).getAllByRole('listitem')
    expect(lines[0]).toHaveTextContent('JP 전 0/23 → 후 10/28 · 증가')
    expect(lines[0]).not.toHaveTextContent('판단 보류')
    expect(lines[1]).toHaveTextContent('KR 전 0/4 → 후 0/2 · 판단 보류(표본 부족)')
    expect(within(card).getByText('문의 2건')).toBeInTheDocument()
  })

  it('3.1.0은 기준일과 같은 줄에 추정 출시일, 예정 업데이트에는 없다', async () => {
    open()
    const update = await findUpdate('3.1.0')
    const dateLine = within(update).getByText('2026-11-17')
    expect(dateLine).toHaveTextContent('2026-11-17 · 추정 출시일(첫 리뷰 기준)')
    const planned = await findUpdate('3.3.0 (예정)')
    expect(within(planned).queryByText(/추정 출시일\(첫 리뷰 기준\)/)).toBeNull()
  })

  it('KR 줄은 JP와 다른 요소이고 판단 보류', async () => {
    open()
    const update = await findUpdate('3.1.0')
    const card = within(update).getByRole('link', { name: /타이틀 복귀 오류/ })
    const lines = within(card).getAllByRole('listitem')
    expect(lines).toHaveLength(2)
    expect(lines[1]).not.toBe(lines[0])
    expect(lines[1]).toHaveTextContent(/^KR/)
    expect(lines[1]).toHaveTextContent('판단 보류(표본 부족)')
  })
})

describe('타임라인 그 밖', () => {
  it('업데이트를 서버 순서대로 그리고 예정이 맨 위', async () => {
    const { container } = open()
    await findUpdate('3.1.0')
    const rows = [...container.querySelectorAll('article[aria-label^="업데이트 "]')]
    expect(rows.length).toBeGreaterThan(1)
    const planned = rows[0]
    expect(within(planned as HTMLElement).getByText('· 예정')).toBeInTheDocument()
    expect(within(planned as HTMLElement).getByText('데모용 가상 데이터')).toBeInTheDocument()
    expect(within(planned as HTMLElement).getByRole('button', { name: '릴리스 노트 등록' })).toBeEnabled()
  })

  it('보류 건수와 긴급 높음 건수 문구, 링크', async () => {
    open()
    const hold = await screen.findByRole('link', { name: /^보류: 리뷰 \d+ · 문의 \d+$/ })
    expect(hold).toHaveAttribute('href', `/apps/${PACKAGE_ID}/holds`)
    const ungrouped = screen.getByRole('link', { name: /^긴급 높음\(묶이지 않음\): 리뷰 \d+ · 문의 \d+$/ })
    expect(ungrouped).toHaveAttribute('href', `/apps/${PACKAGE_ID}/ungrouped`)
  })

  it('새 글 넣기 목록과 넣기 버튼, 처리 과정 영역', async () => {
    open()
    const section = await screen.findByRole('region', { name: '새 글 넣기' })
    const buttons = within(section).getAllByRole('button')
    expect(buttons.length).toBeGreaterThan(0)
    for (const button of buttons) {
      expect(button).toBeEnabled()
      expect(button).toHaveTextContent('넣기')
      expect(button).not.toHaveAttribute('title')
    }
    const process = screen.getByRole('region', { name: '처리 과정' })
    expect(process).toHaveTextContent('새 글을 넣으면 처리 과정이 여기에 쌓입니다.')
  })

  it('조회 실패 시 안내와 다시 시도', async () => {
    let fail = true
    const { restore: r } = open(undefined, (api) => ({
      ...api,
      getTimeline: (id) => (fail ? Promise.reject(new Error('x')) : api.getTimeline(id)),
    }))
    void r
    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('불러오지 못했습니다. 다시 시도해 주세요.')
    fail = false
    fireEvent.click(within(alert).getByRole('button', { name: '다시 시도' }))
    await waitFor(() => expect(screen.getByRole('article', { name: '업데이트 3.1.0' })).toBeInTheDocument())
  })

  it('한 번 불러온 뒤 다시 불러오기가 실패해도 목록은 남고 안내가 함께 보인다', async () => {
    let fail = false
    const { queryClient } = open(undefined, (api) => ({
      ...api,
      getTimeline: (id) => (fail ? Promise.reject(new Error('x')) : api.getTimeline(id)),
    }))
    await findUpdate('3.1.0')
    fail = true
    await queryClient.refetchQueries()
    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('불러오지 못했습니다. 다시 시도해 주세요.')
    expect(screen.getByRole('article', { name: '업데이트 3.1.0' })).toBeInTheDocument()
    fail = false
    fireEvent.click(within(alert).getByRole('button', { name: '다시 시도' }))
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
    expect(screen.getByRole('article', { name: '업데이트 3.1.0' })).toBeInTheDocument()
  })
})
