import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { queryKeys } from '@/api/queryKeys'
import type { Timeline } from '@/api/types'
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

const issueRow = (update: HTMLElement) => within(update).getByRole('link', { name: /타이틀 복귀 오류/ })

describe('이슈 목록 (SC-1)', () => {
  it('화면 제목 "이슈", 3.1.0 아래에 타이틀 복귀 오류 행', async () => {
    open()
    expect(await screen.findByRole('heading', { level: 1, name: '이슈' })).toBeInTheDocument()
    const update = await findUpdate('3.1.0')
    expect(issueRow(update)).toHaveAttribute('href', `/apps/${PACKAGE_ID}/issues/ISS-001`)
  })

  it('행에 JP 전후 건수와 증가, 문의 건수', async () => {
    open()
    const row = issueRow(await findUpdate('3.1.0'))
    const lines = within(row).getAllByRole('listitem')
    expect(lines[0]).toHaveTextContent('JP 전 0/23 → 후 10/28 · 증가')
    expect(lines[0]).not.toHaveTextContent('판단 보류')
    expect(lines[1]).toHaveTextContent('KR 전 0/4 → 후 0/2 · 판단 보류(표본 부족)')
    expect(within(row).getByText('문의 2건')).toBeInTheDocument()
  })

  it('KR 줄은 JP와 다른 요소이고 판단 보류', async () => {
    open()
    const lines = within(issueRow(await findUpdate('3.1.0'))).getAllByRole('listitem')
    expect(lines).toHaveLength(2)
    expect(lines[1]).not.toBe(lines[0])
    expect(lines[1]).toHaveTextContent(/^KR/)
    expect(lines[1]).toHaveTextContent('판단 보류(표본 부족)')
  })

  it('3.1.0 머리줄은 기준일과 같은 줄에 추정 출시일, 예정 업데이트에는 없다', async () => {
    open()
    const update = await findUpdate('3.1.0')
    const dateLine = within(update).getByText('2026-11-17', { exact: false })
    expect(dateLine).toHaveTextContent('2026-11-17 · 추정 출시일(첫 리뷰 기준)')
    const planned = await findUpdate('3.3.0 (예정)')
    expect(within(planned).queryByText(/추정 출시일\(첫 리뷰 기준\)/)).toBeNull()
  })

  it('행에는 주의가 필요한 꼬리표만: 유형 꼬리표는 없고, 상태는 꼬리표가 아닌 작은 글자다', async () => {
    open()
    const row = issueRow(await findUpdate('3.1.0'))
    expect(within(row).queryByText('버그')).toBeNull()
    // 상태(SC-4 ④에서 목록 행으로도 확인)는 색 꼬리표가 아니라 건수 줄의 글자
    const status = within(row).getByText('열림')
    expect(status.className).not.toMatch(/bg-tag-/)
  })
})

describe('이슈 목록 그 밖', () => {
  it('이슈가 있는 업데이트를 서버 순서대로 먼저, 이슈가 없는 업데이트는 맨 아래 접기 안에 순서대로', async () => {
    const { container, queryClient } = open()
    await findUpdate('3.1.0')
    const timeline = queryClient.getQueryData<Timeline>(queryKeys.timeline(PACKAGE_ID))
    expect(timeline).toBeDefined()
    const serverOrder = timeline!.updates.map((u) => `업데이트 ${u.label}`)
    const withIssues = timeline!.updates.filter((u) => u.issues.length > 0).map((u) => `업데이트 ${u.label}`)
    const quiet = timeline!.updates.filter((u) => u.issues.length === 0).map((u) => `업데이트 ${u.label}`)
    expect(quiet.length).toBeGreaterThan(0)

    const rendered = [...container.querySelectorAll('article[aria-label^="업데이트 "]')].map((a) =>
      a.getAttribute('aria-label'),
    )
    expect(rendered).toEqual([...withIssues, ...quiet])
    expect([...rendered].sort()).toEqual([...serverOrder].sort())

    const quietList = screen.getByRole('list', { name: '이슈가 없는 업데이트' })
    const details = quietList.closest('details') as HTMLDetailsElement
    expect(details.open).toBe(false)
    expect(within(details).getByText('이슈가 없는 업데이트')).toBeInTheDocument()
  })

  it('예정 업데이트는 접기 안 한 줄: 이름, 상태, 가상 데이터 꼬리표. 등록 버튼은 이 화면에 없다', async () => {
    open()
    const planned = await findUpdate('3.3.0 (예정)')
    expect(within(planned).getByText('· 예정')).toBeInTheDocument()
    expect(within(planned).getByText('데모용 가상 데이터')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^릴리스 노트 등록/ })).toBeNull()
  })

  it('조회 실패 시 안내와 다시 시도', async () => {
    let fail = true
    open(undefined, (api) => ({
      ...api,
      getTimeline: (id) => (fail ? Promise.reject(new Error('x')) : api.getTimeline(id)),
    }))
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

describe('보류함 탭의 서버 건수', () => {
  it('보류와 긴급 높음(묶이지 않음) 탭에 서버 건수, 링크', async () => {
    open(`/apps/${PACKAGE_ID}/holds`)
    const tabs = screen.getByRole('tablist', { name: '보류함 목록' })
    const hold = await within(tabs).findByRole('tab', { name: /^보류리뷰 \d+ · 문의 \d+$/ })
    expect(hold).toHaveAttribute('href', `/apps/${PACKAGE_ID}/holds`)
    expect(hold).toHaveAttribute('aria-selected', 'true')
    const ungrouped = within(tabs).getByRole('tab', { name: /^긴급 높음\(묶이지 않음\)리뷰 \d+ · 문의 \d+$/ })
    expect(ungrouped).toHaveAttribute('href', `/apps/${PACKAGE_ID}/ungrouped`)
  })
})

describe('준비 카드 목록', () => {
  it('예정 업데이트만 한 행씩: 이름, 가상 데이터 꼬리표, 등록 버튼', async () => {
    open(`/apps/${PACKAGE_ID}/prep-cards`)
    expect(await screen.findByRole('heading', { level: 1, name: '준비 카드' })).toBeInTheDocument()
    const list = await screen.findByRole('list', { name: '예정 업데이트' })
    const rows = within(list).getAllByRole('article')
    expect(rows.length).toBeGreaterThan(0)
    const planned = within(list).getByRole('article', { name: '업데이트 3.3.0 (예정)' })
    expect(within(planned).getByText('데모용 가상 데이터')).toBeInTheDocument()
    expect(within(planned).getByRole('button', { name: /^릴리스 노트 등록/ })).toBeEnabled()
    expect(within(list).queryByRole('article', { name: '업데이트 3.1.0' })).toBeNull()
  })
})
