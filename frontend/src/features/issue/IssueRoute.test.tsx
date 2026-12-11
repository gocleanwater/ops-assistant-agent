import { cleanup, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it } from 'vitest'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { renderApp } from '@/test/renderApp'

// 이슈 상세 화면의 틀: 머리와 탭 네 개 (DESIGN 7.2). 초안 패널은 막지 않고 그대로 그린다.

const ISSUE_ID = 'ISS-001'
const ISSUE_TITLE = '타이틀 복귀 오류'
const TABS = ['개요', '묶인 글', '다음 할 일', '초안']

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
})

function open(search = '', issueId = ISSUE_ID) {
  const location = { pathname: '', search: '' }
  const result = renderApp(`/apps/${PACKAGE_ID}/issues/${issueId}${search}`, undefined, {
    onLocation: (pathname, s) => {
      location.pathname = pathname
      location.search = s
    },
  })
  restore = result.restore
  return { ...result, location }
}

const tab = (name: string) => screen.getByRole('tab', { name })
const PANEL_IDS: Record<string, string> = {
  개요: 'issue-panel-overview',
  '묶인 글': 'issue-panel-posts',
  '다음 할 일': 'issue-panel-actions',
  초안: 'issue-panel-drafts',
}
/**
 * 숨긴 패널도 찾는다(패널은 늘 그려 두고 hidden만 바꾼다). 숨긴 요소는 이름이 계산되지 않아
 * 탭의 aria-controls로 찾고, 그 패널이 그 탭 이름으로 이어져 있는지 확인한다.
 */
function panel(name: string): HTMLElement {
  const id = tab(name).getAttribute('aria-controls')
  expect(id).toBe(PANEL_IDS[name])
  const element = document.getElementById(id as string) as HTMLElement
  expect(element).toHaveAttribute('role', 'tabpanel')
  expect(element).toHaveAttribute('aria-labelledby', tab(name).id)
  return element
}
const main = () => within(screen.getByRole('main'))

function expectSelected(name: string) {
  for (const other of TABS) {
    expect(tab(other)).toHaveAttribute('aria-selected', String(other === name))
    if (other === name) expect(panel(other)).toBeVisible()
    else expect(panel(other)).not.toBeVisible()
  }
}

async function ready() {
  await screen.findByRole('heading', { level: 1, name: ISSUE_TITLE })
}

describe('이슈 상세 머리와 탭', () => {
  it('뒤로 링크는 이슈 목록, 제목은 h1, 탭 네 개 중 개요가 기본', async () => {
    open()
    await ready()
    expect(main().getByRole('link', { name: '이슈' })).toHaveAttribute('href', `/apps/${PACKAGE_ID}`)
    const list = screen.getByRole('tablist', { name: '이슈 내용' })
    expect(within(list).getAllByRole('tab').map((t) => t.textContent)).toEqual(TABS)
    expectSelected('개요')
    // 고른 탭만 Tab 키 정지점
    expect(tab('개요')).toHaveAttribute('tabindex', '0')
    expect(tab('초안')).toHaveAttribute('tabindex', '-1')
  })

  it('탭을 누르면 ?tab=이 바뀌고 그 패널만 보인다', async () => {
    const { location } = open()
    await ready()
    fireEvent.click(tab('묶인 글'))
    await waitFor(() => expect(location.search).toBe('?tab=posts'))
    expectSelected('묶인 글')
    expect(await within(panel('묶인 글')).findByRole('heading', { name: '묶인 글 14건' })).toBeVisible()
    fireEvent.click(tab('다음 할 일'))
    await waitFor(() => expect(location.search).toBe('?tab=actions'))
    expectSelected('다음 할 일')
    expect(within(panel('다음 할 일')).getByRole('heading', { name: '빠진 정보' })).toBeVisible()
  })

  it('주소의 ?tab=으로 바로 열고, 모르는 값이면 개요', async () => {
    open('?tab=drafts')
    await ready()
    expectSelected('초안')
    cleanup()
    restore?.()
    restore = undefined
    open('?tab=nope')
    await ready()
    expectSelected('개요')
  })

  it('좌우 화살표·Home·End로 옆 탭을 바로 열고 초점도 옮긴다', async () => {
    open()
    await ready()
    fireEvent.keyDown(tab('개요'), { key: 'ArrowRight' })
    await waitFor(() => expectSelected('묶인 글'))
    expect(tab('묶인 글')).toHaveFocus()
    fireEvent.keyDown(tab('묶인 글'), { key: 'End' })
    await waitFor(() => expectSelected('초안'))
    expect(tab('초안')).toHaveFocus()
    fireEvent.keyDown(tab('초안'), { key: 'ArrowRight' })
    await waitFor(() => expectSelected('개요'))
    fireEvent.keyDown(tab('개요'), { key: 'ArrowLeft' })
    await waitFor(() => expectSelected('초안'))
    fireEvent.keyDown(tab('초안'), { key: 'Home' })
    await waitFor(() => expectSelected('개요'))
  })

  it('개요의 "초안 검토"는 초안 탭을 열고 초점을 그 패널로 옮긴다', async () => {
    const { location } = open()
    await ready()
    fireEvent.click(within(panel('개요')).getByRole('link', { name: '초안 검토' }))
    await waitFor(() => expect(location.search).toBe('?tab=drafts'))
    expectSelected('초안')
    await waitFor(() => expect(panel('초안')).toHaveFocus())
    expect(await within(panel('초안')).findByRole('article', { name: '개발팀 티켓 초안' })).toBeVisible()
  })

  it('없는 이슈는 안내만 보이고 탭이 없다', async () => {
    open('', 'ISS-999')
    expect(await screen.findByText('이 이슈를 찾을 수 없습니다.')).toBeInTheDocument()
    expect(screen.queryByRole('tablist')).toBeNull()
    expect(main().getByRole('link', { name: '이슈' })).toBeInTheDocument()
  })
})

describe('탭을 넘겨도 입력이 남는다', () => {
  it('초안 제목을 고친 채 개요로 갔다 돌아오면 고친 값과 "수정 후 승인"이 그대로', async () => {
    const user = userEvent.setup()
    open('?tab=drafts')
    await ready()
    const card = await within(panel('초안')).findByRole('article', { name: '개발팀 티켓 초안' })
    const title = await within(card).findByLabelText('제목')
    await user.clear(title)
    await user.type(title, '고친 제목')

    await user.click(tab('개요'))
    await waitFor(() => expectSelected('개요'))
    await user.click(tab('묶인 글'))
    await waitFor(() => expectSelected('묶인 글'))
    await user.click(tab('초안'))
    await waitFor(() => expectSelected('초안'))

    const again = within(panel('초안')).getByRole('article', { name: '개발팀 티켓 초안' })
    expect(again).toBe(card)
    expect(within(again).getByLabelText('제목')).toHaveValue('고친 제목')
    expect(within(again).getByRole('button', { name: '수정 후 승인' })).toBeInTheDocument()
  })

  it('반려 사유를 고르다 탭을 넘겨도 반려 입력이 열린 채 남는다', async () => {
    const user = userEvent.setup()
    open('?tab=drafts')
    await ready()
    const card = await within(panel('초안')).findByRole('article', { name: '개발팀 티켓 초안' })
    await user.click(await within(card).findByRole('button', { name: '반려' }))
    await user.selectOptions(within(card).getByLabelText('반려 사유'), 'OTHER')
    await user.type(within(card).getByLabelText('기타 사유'), '다른 이슈')

    await user.click(tab('다음 할 일'))
    await waitFor(() => expectSelected('다음 할 일'))
    await user.click(tab('초안'))
    await waitFor(() => expectSelected('초안'))

    expect(within(card).getByLabelText('반려 사유')).toHaveValue('OTHER')
    expect(within(card).getByLabelText('기타 사유')).toHaveValue('다른 이슈')
  })
})

describe('묶인 글 탭의 옮기기', () => {
  it('"옮기기" → 창 → 확정하면 결과 한 줄이 묶인 글 탭에 보인다', async () => {
    const user = userEvent.setup()
    open('?tab=posts')
    await ready()
    const posts = within(panel('묶인 글'))
    const buttons = await posts.findAllByRole('button', { name: /^글 .+ 옮기기$/ })
    await user.click(buttons[0])
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).queryByText('그 외로 닫기')).not.toBeInTheDocument()
    await user.click(await within(dialog).findByRole('radio', { name: /시간 갱신 실패/ }))
    await user.click(within(dialog).getByRole('button', { name: '확정' }))
    const notice = await posts.findByText("'시간 갱신 실패' 이슈로 옮겼습니다")
    expect(notice).toBeVisible()
    expect(posts.getByRole('link', { name: '이슈 열기' })).toBeInTheDocument()
    // 옮긴 뒤 묶인 글 total은 서버 값으로 바뀐다
    expect(await posts.findByRole('heading', { name: '묶인 글 13건' })).toBeInTheDocument()
  })
})
