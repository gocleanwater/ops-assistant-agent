import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/api/client'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { holdsPath, issuePath, notGroupedPath, ungroupedPath } from '@/app/paths'
import { renderHolds } from './testHelpers'

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
})

function open(path: string, override?: Parameters<typeof renderHolds>[1]) {
  const result = renderHolds(path, override)
  restore = result.restore
  return result
}

// 서버 순서(최근 글 먼저). 화면은 다시 정렬하지 않는다
const HOLD_IDS_IN_ORDER = [
  'R-00466',
  'R-00427',
  'R-00402',
  'R-00334',
  'Q-012',
  'Q-016',
  'R-00331',
  'R-00471',
]

async function holdsList() {
  return within(await screen.findByRole('region', { name: '보류함' }))
}

function moveButton(postId: string) {
  return screen.getByRole('button', { name: `글 ${postId} 옮기기` })
}

async function holdTabText() {
  // 건수는 타임라인 응답이 온 뒤에 붙는다
  const tab = await screen.findByRole('tab', { name: /^보류.*리뷰 \d+ · 문의 \d+/ })
  return tab.textContent ?? ''
}

async function issueRowText(user: ReturnType<typeof userEvent.setup>) {
  await user.click(within(screen.getByRole('navigation', { name: '메뉴' })).getByRole('link', { name: /^이슈/ }))
  const row = (await screen.findByText(/타이틀 복귀 오류/)).closest('a')
  return row?.textContent ?? ''
}

describe('보류함', () => {
  it('글 8건이 서버 순서대로, 보류 이유와 "유형 없음"·"긴급도 없음", "옮기기" 버튼', async () => {
    open(holdsPath(PACKAGE_ID))
    const view = await holdsList()
    expect(await screen.findByRole('heading', { level: 1, name: '보류함' })).toBeInTheDocument()
    expect(
      view.getByText('에이전트가 유형이나 소속을 정하지 못해 사람에게 넘긴 글입니다.'),
    ).toBeInTheDocument()
    await waitFor(() => expect(view.getAllByRole('button', { name: /옮기기$/ })).toHaveLength(8))
    const buttons = view.getAllByRole('button', { name: /옮기기$/ })
    expect(buttons.map((b) => b.getAttribute('aria-label'))).toEqual(
      HOLD_IDS_IN_ORDER.map((id) => `글 ${id} 옮기기`),
    )
    expect(view.getAllByText('보류 이유: 증상 불명')).toHaveLength(2)
    expect(view.getByText('보류 이유: 처리 실패')).toBeInTheDocument()
    // R-00471은 유형·긴급도가 없는 글
    const row = moveButton('R-00471').closest('div.flex') as HTMLElement
    expect(within(row).getByText('유형 없음')).toBeInTheDocument()
    expect(within(row).getByText('긴급도 없음')).toBeInTheDocument()
    expect(view.getByText('1–8 / 전체 8건')).toBeInTheDocument()
  })

  it('보류 글을 이슈로 옮기면 보류함과 탭 숫자와 이슈 행 건수가 서버 값으로 바뀐다', async () => {
    const user = userEvent.setup()
    open(holdsPath(PACKAGE_ID))
    const cardBefore = await issueRowText(user)
    expect(cardBefore).toBeTruthy()
    await user.click(within(screen.getByRole('navigation', { name: '메뉴' })).getByRole('link', { name: /^보류함/ }))
    const view = await holdsList()
    await view.findByRole('button', { name: '글 R-00402 옮기기' })
    const holdBefore = await holdTabText()
    await user.click(moveButton('R-00402'))
    const dialog = await screen.findByRole('dialog', { name: '글 옮기기' })
    await user.click(await within(dialog).findByRole('radio', { name: /타이틀 복귀 오류/ }))
    await user.click(within(dialog).getByRole('button', { name: '확정' }))

    expect(await view.findByText("'타이틀 복귀 오류' 이슈로 옮겼습니다")).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await waitFor(() => expect(view.getAllByRole('button', { name: /옮기기$/ })).toHaveLength(7))
    expect(view.queryByRole('button', { name: '글 R-00402 옮기기' })).not.toBeInTheDocument()
    await waitFor(async () => expect(await holdTabText()).not.toBe(holdBefore))
    expect(
      within(view.getByRole('status')).getByRole('link', { name: '이슈 열기' }),
    ).toHaveAttribute('href', issuePath(PACKAGE_ID, 'ISS-001'))
    // 이슈 행의 건수도 서버가 준 값으로 바뀐다 (REVIEW 보류 글이 JP 리뷰로 더해짐)
    await waitFor(async () => expect(await issueRowText(user)).not.toBe(cardBefore))
  })

  it('"새 이슈로 빼기": 빈 제목은 확정할 수 없고, 입력 후 확정하면 결과 문구와 새 이슈 링크', async () => {
    const user = userEvent.setup()
    open(holdsPath(PACKAGE_ID))
    await screen.findByRole('button', { name: '글 R-00466 옮기기' })
    await user.click(moveButton('R-00466'))
    const dialog = await screen.findByRole('dialog')
    const confirm = within(dialog).getByRole('button', { name: '확정' })
    expect(confirm).toBeDisabled()
    await user.click(within(dialog).getByRole('radio', { name: '새 이슈로 빼기' }))
    expect(confirm).toBeDisabled()
    const input = within(dialog).getByLabelText('새 이슈 제목')
    expect(input).toHaveAttribute('maxlength', '60')
    expect(within(dialog).getByText('최대 60자')).toBeInTheDocument()
    await user.type(input, '   ')
    expect(confirm).toBeDisabled()
    await user.type(input, ' 구매 아이템 사라짐 ')
    expect(confirm).toBeEnabled()
    await user.click(confirm)

    const notice = await screen.findByText("새 이슈 '구매 아이템 사라짐'을(를) 만들어 옮겼습니다")
    const link = within(notice.closest('[role="status"]') as HTMLElement).getByRole('link', {
      name: '이슈 열기',
    })
    expect(link.getAttribute('href')).toMatch(/\/issues\/.+/)
    await user.click(link)
    expect((await screen.findAllByText('해석 없음(정정으로 만든 이슈)')).length).toBeGreaterThan(0)
    expect(await screen.findByText('초안 없음(방문자가 만든 이슈)')).toBeInTheDocument()
  })

  it('"그 외로 닫기"는 보류함의 창에 있고, 닫으면 보류함에서 사라진다', async () => {
    const user = userEvent.setup()
    open(holdsPath(PACKAGE_ID))
    await screen.findByRole('button', { name: '글 R-00471 옮기기' })
    await user.click(moveButton('R-00471'))
    const dialog = await screen.findByRole('dialog')
    expect(
      within(dialog).getByText(
        '버그 제보가 아닌 글로 닫습니다. 처음으로 되돌리기 전에는 보류함에 돌아오지 않습니다.',
      ),
    ).toBeInTheDocument()
    await user.click(within(dialog).getByRole('radio', { name: /그 외로 닫기/ }))
    await user.click(within(dialog).getByRole('button', { name: '확정' }))
    expect(await screen.findByText('그 외로 닫았습니다')).toBeInTheDocument()
    await waitFor(() =>
      expect(screen.queryByRole('button', { name: '글 R-00471 옮기기' })).not.toBeInTheDocument(),
    )
  })

  it('실패하면 창이 열린 채 서버 message를 보여 주고, 연타해도 movePost는 한 번', async () => {
    const user = userEvent.setup()
    const movePost = vi.fn(() =>
      Promise.reject(new ApiError(409, 'INVALID_MOVE', '이 글은 그곳으로 옮길 수 없습니다.')),
    )
    open(holdsPath(PACKAGE_ID), (api) => ({ ...api, movePost }) as typeof api)
    await screen.findByRole('button', { name: '글 R-00402 옮기기' })
    await user.click(moveButton('R-00402'))
    const dialog = await screen.findByRole('dialog')
    await user.click(await within(dialog).findByRole('radio', { name: /타이틀 복귀 오류/ }))
    const confirm = within(dialog).getByRole('button', { name: '확정' })
    // 같은 틱에 두 번 눌러도 한 번만 나간다
    confirm.click()
    confirm.click()
    expect(await within(dialog).findByRole('alert')).toHaveTextContent(
      '이 글은 그곳으로 옮길 수 없습니다.',
    )
    expect(movePost).toHaveBeenCalledTimes(1)
    expect(screen.getByRole('dialog')).toBeInTheDocument()
  })
})

describe('이슈 상세의 옮기기', () => {
  it('"그 외로 닫기"가 없고, 다른 이슈로 옮기면 양쪽 이슈에 정정 전 기준 표시와 "운영자가 옮김"', async () => {
    const user = userEvent.setup()
    // 옮기기 버튼은 이슈 상세의 '묶인 글' 탭에 있다
    open(`${issuePath(PACKAGE_ID, 'ISS-001')}?tab=posts`)
    const detail = within(await screen.findByRole('region', { name: '이슈 상세' }))
    const buttons = await detail.findAllByRole('button', { name: /^글 .+ 옮기기$/ })
    const label = buttons[0].getAttribute('aria-label') as string
    const postId = label.split(' ')[1]
    await user.click(buttons[0])
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).queryByText('그 외로 닫기')).not.toBeInTheDocument()
    const current = await within(dialog).findByRole('radio', { name: /타이틀 복귀 오류/ })
    expect(current).toBeDisabled()
    expect(within(dialog).getByText('지금 이슈')).toBeInTheDocument()
    await user.click(within(dialog).getByRole('radio', { name: /시간 갱신 실패/ }))
    await user.click(within(dialog).getByRole('button', { name: '확정' }))
    expect(await detail.findByText("'시간 갱신 실패' 이슈로 옮겼습니다")).toBeInTheDocument()
    // 옮긴 이슈(ISS-001)는 정정 전 기준 표시가 붙는다
    expect((await detail.findAllByText('정정 전 기준 · 다시 계산하지 않음')).length).toBeGreaterThan(0)
    expect(detail.queryByRole('button', { name: `글 ${postId} 옮기기` })).not.toBeInTheDocument()

    // 도착 이슈에도 표시가 붙고, 옮겨 간 글의 소속 이유는 "운영자가 옮김"
    await user.click(
      within(detail.getByText("'시간 갱신 실패' 이슈로 옮겼습니다").closest('[role="status"]') as HTMLElement).getByRole('link', { name: '이슈 열기' }),
    )
    const target = within(await screen.findByRole('region', { name: '이슈 상세' }))
    expect(await target.findByRole('heading', { level: 1, name: '시간 갱신 실패' })).toBeInTheDocument()
    // 도착 이슈는 개요 탭으로 열린다. 묶인 글 탭으로 넘겨 옮겨 온 글을 본다
    await user.click(target.getByRole('tab', { name: '묶인 글' }))
    expect(target.getByRole('tab', { name: '묶인 글' })).toHaveAttribute('aria-selected', 'true')
    expect(await target.findByText('운영자가 옮김')).toBeInTheDocument()
    expect((await target.findAllByText('정정 전 기준 · 다시 계산하지 않음')).length).toBeGreaterThan(0)
  })
})

describe('보류함 탭', () => {
  it('두 탭으로 오가고, 고른 탭만 켜지고, 메뉴의 보류함은 두 경로 모두에서 켜진다', async () => {
    const user = userEvent.setup()
    open(holdsPath(PACKAGE_ID))
    const holdsTab = await screen.findByRole('tab', { name: /^보류/ })
    const ungroupedTab = screen.getByRole('tab', { name: /^긴급 높음\(묶이지 않음\)/ })
    expect(holdsTab).toHaveAttribute('aria-selected', 'true')
    expect(ungroupedTab).toHaveAttribute('aria-selected', 'false')
    const menu = within(screen.getByRole('navigation', { name: '메뉴' }))
    expect(menu.getByRole('link', { name: /^보류함/ })).toHaveAttribute('aria-current', 'page')

    await user.click(ungroupedTab)
    expect(await screen.findByRole('region', { name: '긴급 높음(묶이지 않음)' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1, name: '보류함' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: /^긴급 높음\(묶이지 않음\)/ })).toHaveAttribute('aria-selected', 'true')
    expect(menu.getByRole('link', { name: /^보류함/ })).toHaveAttribute('aria-current', 'page')

    await user.click(screen.getByRole('tab', { name: /^보류/ }))
    expect(await screen.findByRole('region', { name: '보류함' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: /^보류/ })).toHaveAttribute('aria-selected', 'true')
  })

  it('탭에서 좌우 화살표로 옮기면 초점이 새 탭에 남는다(화면 제목으로 튀지 않는다)', async () => {
    const user = userEvent.setup()
    open(holdsPath(PACKAGE_ID))
    const holdsTab = await screen.findByRole('tab', { name: /^보류/ })
    holdsTab.focus()
    await user.keyboard('{ArrowRight}')
    expect(await screen.findByRole('region', { name: '긴급 높음(묶이지 않음)' })).toBeInTheDocument()
    const ungroupedTab = screen.getByRole('tab', { name: /^긴급 높음\(묶이지 않음\)/ })
    expect(ungroupedTab).toHaveAttribute('aria-selected', 'true')
    await waitFor(() => expect(ungroupedTab).toHaveFocus())

    await user.keyboard('{ArrowLeft}')
    expect(await screen.findByRole('region', { name: '보류함' })).toBeInTheDocument()
    const back = screen.getByRole('tab', { name: /^보류/ })
    expect(back).toHaveAttribute('aria-selected', 'true')
    await waitFor(() => expect(back).toHaveFocus())
  })

  it('탭 옆 건수는 서버가 준 보류·긴급 높음 건수 글 그대로다', async () => {
    open(holdsPath(PACKAGE_ID))
    expect((await holdTabText())).toMatch(/리뷰 \d+ · 문의 \d+/)
    expect(
      (await screen.findByRole('tab', { name: /^긴급 높음\(묶이지 않음\).*리뷰 \d+ · 문의 \d+/ })).textContent,
    ).toMatch(/리뷰 \d+ · 문의 \d+/)
  })
})

describe('묶이지 않은 글', () => {
  it('고정 문구와 5건이 나오고 "옮기기" 버튼은 없다', async () => {
    open(ungroupedPath(PACKAGE_ID))
    const view = within(await screen.findByRole('region', { name: '긴급 높음(묶이지 않음)' }))
    expect(
      await view.findByText(
        '버그 증상이 없어 이슈로 묶지 않은 글 중 긴급도가 높은 글입니다. 계정·결제 문의 처리는 이번 범위 밖입니다.',
      ),
    ).toBeInTheDocument()
    await waitFor(() => expect(view.getByText('1–5 / 전체 5건')).toBeInTheDocument())
    expect(view.queryByRole('button', { name: /옮기기/ })).not.toBeInTheDocument()
    expect(view.getAllByText('긴급 높음').length).toBeGreaterThanOrEqual(5)
  })
})

// 계약에 없는 목록이라 가짜 응답 모드에서만 보이는 탭(ApiClient.getNotGrouped)
describe('묶지 않은 글 탭', () => {
  const NOT_GROUPED_TAB = /^묶지 않은 글$/

  it('보류함 탭이 세 개이고, 새 탭에는 건수가 붙지 않으며, 탭으로 오가도 메뉴의 보류함이 켜진다', async () => {
    const user = userEvent.setup()
    open(holdsPath(PACKAGE_ID))
    const tablist = await screen.findByRole('tablist', { name: '보류함 목록' })
    // 건수가 붙은 뒤에 세면 탭 이름이 안정된다
    await screen.findByRole('tab', { name: /^보류.*리뷰 \d+ · 문의 \d+/ })
    const tabs = within(tablist).getAllByRole('tab')
    expect(tabs.map((tab) => tab.textContent?.split('리뷰')[0])).toEqual([
      '보류',
      '긴급 높음(묶이지 않음)',
      '묶지 않은 글',
    ])
    expect(tabs[2]).toHaveTextContent(/^묶지 않은 글$/)
    expect(tabs[2]).toHaveAttribute('aria-selected', 'false')

    await user.click(tabs[2])
    expect(await screen.findByRole('region', { name: '묶지 않은 글' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1, name: '보류함' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: NOT_GROUPED_TAB })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('tab', { name: /^보류/ })).toHaveAttribute('aria-selected', 'false')
    const menu = within(screen.getByRole('navigation', { name: '메뉴' }))
    expect(menu.getByRole('link', { name: /^보류함/ })).toHaveAttribute('aria-current', 'page')

    await user.click(screen.getByRole('tab', { name: /^긴급 높음\(묶이지 않음\)/ }))
    expect(await screen.findByRole('region', { name: '긴급 높음(묶이지 않음)' })).toBeInTheDocument()
  })

  it('안내 문구와 서버가 준 전체 건수, 유형 꼬리표와 판단 이유가 보이고 "옮기기"는 없다', async () => {
    open(notGroupedPath(PACKAGE_ID))
    const view = within(await screen.findByRole('region', { name: '묶지 않은 글' }))
    expect(
      view.getByText(
        '이슈에 묶지 않고 유형만 기록한 글입니다. 칭찬, 요청, 과금 의견, 계정 문의와 보류함에서 그 외로 닫은 글이 여기에 모입니다.',
      ),
    ).toBeInTheDocument()
    await waitFor(() => expect(view.getByText('1–20 / 전체 29건')).toBeInTheDocument())
    expect(view.queryByRole('button', { name: /옮기기/ })).not.toBeInTheDocument()
    // 긴급 높음 글이 앞에 오고, 긴급도가 낮은 일반 글은 다음 쪽까지 이어진다
    expect(view.getAllByText('긴급 높음')).toHaveLength(5)
    expect(view.getByText('다른 유저의 매너를 알리는 글이라 버그 이슈에 묶지 않았습니다.')).toBeInTheDocument()
    expect(
      screen.getByText("이 목록은 보기 전용입니다. 보류함에서 '그 외로 닫기' 한 글도 여기에 나옵니다."),
    ).toBeInTheDocument()
  })

  it('다음 쪽으로 넘기면 나머지 글이 나온다', async () => {
    const user = userEvent.setup()
    open(notGroupedPath(PACKAGE_ID))
    const view = within(await screen.findByRole('region', { name: '묶지 않은 글' }))
    await waitFor(() => expect(view.getByText('1–20 / 전체 29건')).toBeInTheDocument())
    await user.click(view.getByRole('button', { name: /다음/ }))
    await waitFor(() => expect(view.getByText('21–29 / 전체 29건')).toBeInTheDocument())
  })

  it("보류함에서 '그 외로 닫기' 한 글이 묶지 않은 글 탭에 더해진다", async () => {
    const user = userEvent.setup()
    open(notGroupedPath(PACKAGE_ID))
    const before = within(await screen.findByRole('region', { name: '묶지 않은 글' }))
    await waitFor(() => expect(before.getByText('1–20 / 전체 29건')).toBeInTheDocument())

    await user.click(screen.getByRole('tab', { name: /^보류/ }))
    await screen.findByRole('button', { name: '글 R-00466 옮기기' })
    await user.click(moveButton('R-00466'))
    const dialog = await screen.findByRole('dialog')
    await user.click(within(dialog).getByRole('radio', { name: /그 외로 닫기/ }))
    await user.click(within(dialog).getByRole('button', { name: '확정' }))
    expect(await screen.findByText('그 외로 닫았습니다')).toBeInTheDocument()

    await user.click(screen.getByRole('tab', { name: NOT_GROUPED_TAB }))
    const after = within(await screen.findByRole('region', { name: '묶지 않은 글' }))
    await waitFor(() => expect(after.getByText('1–20 / 전체 30건')).toBeInTheDocument())
    expect(after.getByText('운영자가 옮김')).toBeInTheDocument()
  })

  it('긴급 높음 탭에서 오른쪽 화살표로 새 탭을 열면 초점이 새 탭에 남는다', async () => {
    const user = userEvent.setup()
    open(ungroupedPath(PACKAGE_ID))
    const ungroupedTab = await screen.findByRole('tab', { name: /^긴급 높음\(묶이지 않음\)/ })
    ungroupedTab.focus()
    await user.keyboard('{ArrowRight}')
    expect(await screen.findByRole('region', { name: '묶지 않은 글' })).toBeInTheDocument()
    const tab = screen.getByRole('tab', { name: NOT_GROUPED_TAB })
    expect(tab).toHaveAttribute('aria-selected', 'true')
    await waitFor(() => expect(tab).toHaveFocus())
    // 끝에서 오른쪽은 처음 탭으로 돈다
    await user.keyboard('{ArrowRight}')
    expect(await screen.findByRole('region', { name: '보류함' })).toBeInTheDocument()
  })

  describe('getNotGrouped가 없는 클라이언트(실제 서버)', () => {
    const withoutNotGrouped = (api: Parameters<NonNullable<Parameters<typeof renderHolds>[1]>>[0]) => {
      const rest = { ...api }
      delete rest.getNotGrouped
      return rest
    }

    it('탭이 두 개뿐이다', async () => {
      open(holdsPath(PACKAGE_ID), withoutNotGrouped)
      const tablist = await screen.findByRole('tablist', { name: '보류함 목록' })
      expect(within(tablist).getAllByRole('tab')).toHaveLength(2)
      expect(screen.queryByRole('tab', { name: NOT_GROUPED_TAB })).not.toBeInTheDocument()
    })

    it('새 탭 경로로 들어오면 보류함으로 돌아간다', async () => {
      open(notGroupedPath(PACKAGE_ID), withoutNotGrouped)
      expect(await screen.findByRole('region', { name: '보류함' })).toBeInTheDocument()
      expect(screen.queryByRole('region', { name: '묶지 않은 글' })).not.toBeInTheDocument()
      expect(await screen.findByRole('tab', { name: /^보류/ })).toHaveAttribute('aria-selected', 'true')
    })
  })
})
