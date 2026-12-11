// 시연 장면 SC-1 → SC-3 → SC-4를 처음부터 순서대로 누르는 화면 시나리오 테스트.
// 통과 조건: docs/planning/01-requirements.md 3장. 기대 숫자는 src/api/mock/fixtures.ts와 가짜 서버가 내는 값이다.

import { cleanup, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ApiClient } from '@/api/client'
import { CLAUSES, DRAFTS, PACKAGE_ID, type FixtureTicketDraft } from '@/api/mock/fixtures'
import type { IssuePostsQuery, PostPage, Timeline } from '@/api/types'
import { createMemoryStorage, renderApp, type RenderAppOptions } from './renderApp'

/* 화면 이름 */
const MENU = '메뉴'
const DETAIL_REGION = '이슈 상세'
const DRAFTS_REGION = '초안과 승인'
const UPDATE_310 = '업데이트 3.1.0'
const ISSUE_TITLE = '타이틀 복귀 오류'
const ISSUE_ID = 'ISS-001'
const TICKET_CARD = '개발팀 티켓 초안'
const QUESTION_CARD = '확인 질문 초안'

/* 화면 문구 (문서·labels.ts 그대로) */
const STATUS_OPEN = '열림'
const STATUS_TICKET_APPROVED = '티켓 승인됨'
const RECORD_TICKET = '티켓 생성됨'
const RECORD_QUESTION = '기록됨'
const SYNTHETIC = '데모용 가상 데이터'
const ESTIMATED = '추정 출시일(첫 리뷰 기준)'
const HELD_SMALL_SAMPLE = '판단 보류(표본 부족)'

/* 가짜 데이터의 실제 값 */
const JP_CARD_LINE = 'JP 전 0/23 → 후 10/28'
const JP_DETAIL_LINE = 'JP 전 0/23 → 후 10/28 (버전 미상 1건) · 증가'
const INQUIRY_COUNT = '문의 2건'
const OVERLAPS = '기간 겹침: 3.0.0(11-04), 3.1.1(11-23), 3.2.0(11-26)'
const RELATED_ITEM = '관련 가능성: GLL 무료 체험 이벤트 시작'
const BOUND_ALL = '묶인 글 14건'
const MISSING_ROW = '기기 정보이(가) 필요한 제보 14건 중 12건 미확인'
const MISSING_BUTTON = '기기 정보 미확인 글 12건만 보기'
const BOUND_MISSING = '묶인 글 12건'
const CLAUSE_NUMBER = 'M-05'
const EDITED_SYMPTOM = '고친 증상: GLL 진입 직후 타이틀로 돌아감'
/** 가짜 서버는 UUID 형식의 방문자 ID만 받는다 */
const VISITOR_ID = '00000000-0000-4000-8000-0000000000a1'

const clause = CLAUSES.find((c) => c.number === CLAUSE_NUMBER)!
const ticketFixture = DRAFTS.find(
  (d): d is FixtureTicketDraft => d.kind === 'TICKET' && d.id === 'DRF-ISS-001-TICKET',
)!

// 시나리오는 메뉴와 탭을 오가며 여러 화면을 순서대로 누르므로, 전체 테스트를 함께 돌려 느려질 때를 생각해 한도를 넉넉히 둔다
vi.setConfig({ testTimeout: 30_000 })

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
})

function open(
  path: string,
  override?: (api: ApiClient) => ApiClient,
  options: RenderAppOptions = {},
) {
  const result = renderApp(path, override, { getVisitorId: () => VISITOR_ID, ...options })
  restore = result.restore
  return result
}

const menuLink = (name: string) =>
  within(screen.getByRole('navigation', { name: MENU })).getByRole('link', { name: new RegExp(`^${name}`) })
const detail = () => within(screen.getByRole('region', { name: DETAIL_REGION }))
const drafts = () => within(screen.getByRole('region', { name: DRAFTS_REGION }))

async function findIssueCard() {
  const update = await screen.findByRole('article', { name: UPDATE_310 })
  return within(update).getByRole('link', { name: new RegExp(ISSUE_TITLE) })
}

/** 이슈 상세의 탭을 누르고 그 탭이 골라질 때까지 기다린다 */
async function openTab(user: ReturnType<typeof userEvent.setup>, name: string) {
  const tab = await screen.findByRole('tab', { name })
  await user.click(tab)
  await waitFor(() => expect(screen.getByRole('tab', { name })).toHaveAttribute('aria-selected', 'true'))
}

/** 구역 제목으로 이슈 상세의 한 구역을 찾는다 (골라진 탭 안에서만 찾힌다) */
async function sectionOf(title: string | RegExp) {
  const heading = await detail().findByRole('heading', { name: title })
  return heading.closest('section') as HTMLElement
}

/** 초안 카드를 찾고 본문(결정 버튼)이 다 불려 올 때까지 기다린다 */
async function findDraftCard(name: string) {
  const card = await drafts().findByRole('article', { name })
  await within(card).findByRole('button', { name: /승인/ })
  return card
}

/** 화면 머리(이슈 제목 h1이 있는 header). 꼬리표는 그 안의 '이슈 속성' 묶음에 있다 */
async function headerOf() {
  const heading = await detail().findByRole('heading', { level: 1, name: ISSUE_TITLE })
  return heading.closest('header') as HTMLElement
}

describe('시연 SC-1 → SC-3 → SC-4 (처음부터 순서대로)', () => {
  it('타임라인에서 카드를 열고, 상세를 확인하고, 초안을 승인한 뒤 새로 고침해도 남는다', async () => {
    const user = userEvent.setup()
    const storage = createMemoryStorage()
    open('/', undefined, { storage })

    /* ---------------- SC-1 ---------------- */
    const card = await findIssueCard()
    // SC-1 ① 3.1.0 아래에 "타이틀 복귀 오류" 이슈 카드가 있다
    expect(card).toBeInTheDocument()
    const lines = within(card).getAllByRole('listitem')
    // SC-1 ② JP 전후 건수가 분모와 함께, 가상 문의 건수가 따로
    expect(lines[0]).toHaveTextContent(JP_CARD_LINE)
    expect(lines[0]).toHaveTextContent('증가')
    expect(within(card).getByText(INQUIRY_COUNT)).toBeInTheDocument()
    // SC-1 ③ 추정 출시일 표시
    const update310 = screen.getByRole('article', { name: UPDATE_310 })
    expect(within(update310).getByText(new RegExp(ESTIMATED.replace(/[()]/g, '\\$&')))).toBeInTheDocument()
    // SC-1 ④ KR은 JP와 다른 줄에 판단 보류
    expect(lines).toHaveLength(2)
    expect(lines[1]).not.toBe(lines[0])
    expect(lines[1]).toHaveTextContent(/^KR/)
    expect(lines[1]).toHaveTextContent(HELD_SMALL_SAMPLE)
    expect(lines[0]).not.toHaveTextContent(HELD_SMALL_SAMPLE)
    // SC-4 ④ 준비: 승인 전 이슈 행의 상태는 "열림"
    expect(within(card).getByText(STATUS_OPEN)).toBeInTheDocument()

    /* ---------------- SC-3 ---------------- */
    // 이슈 행을 누르면 그 이슈 화면(제목 h1)이 열리고 메뉴의 "이슈"가 켜진다. 처음 탭은 개요
    await user.click(card)
    expect(await headerOf()).toBeInTheDocument()
    expect(menuLink('이슈')).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('tab', { name: '개요' })).toHaveAttribute('aria-selected', 'true')

    // SC-3 ① 전후 건수(분모 포함)와 "증가", 기간 겹침
    const impact = await sectionOf('업데이트 영향')
    const [jp, kr] = within(within(impact).getAllByRole('list')[0]).getAllByRole('listitem')
    expect(jp).toHaveTextContent(JP_DETAIL_LINE)
    expect(kr).not.toBe(jp)
    expect(kr).toHaveTextContent(HELD_SMALL_SAMPLE)
    expect(within(impact).getByText(OVERLAPS)).toBeInTheDocument()

    // SC-3 ② 관련 가능성 항목이 "가능성" 표현과 "데모용 가상 데이터" 배지로
    const related = within(impact).getByText(RELATED_ITEM)
    expect(related).toHaveTextContent('가능성')
    expect(within(related.parentElement as HTMLElement).getByText(SYNTHETIC)).toBeInTheDocument()
    expect(within(impact).queryByText(/원인/)).toBeNull()

    // SC-3 ③ 빠진 정보가 분모 있는 건수로 보이고 숫자를 누르면 그 글 목록이 그 건수로 열린다
    await openTab(user, '묶인 글')
    expect(await sectionOf(BOUND_ALL)).toBeInTheDocument()
    await openTab(user, '다음 할 일')
    const missing = await sectionOf('빠진 정보')
    const row = within(missing).getByText(/기기 정보이\(가\) 필요한 제보/).closest('li') as HTMLElement
    expect(row).toHaveTextContent(MISSING_ROW)
    await user.click(within(row).getByRole('button', { name: MISSING_BUTTON }))
    // 숫자를 누르면 묶인 글 탭으로 넘어가 걸러진 목록이 보인다
    await waitFor(() => expect(screen.getByRole('tab', { name: '묶인 글' })).toHaveAttribute('aria-selected', 'true'))
    const filteredSection = await sectionOf(BOUND_MISSING)
    expect(within(filteredSection).getByText("'기기 정보' 미확인 글만 보는 중")).toBeInTheDocument()

    // SC-3 ④ 다음 할 일과 조항 번호, 누르면 조항 원문, 닫기
    await openTab(user, '다음 할 일')
    const actions = await sectionOf('다음 할 일')
    const clauseButton = within(actions).getByRole('button', { name: `조항 ${CLAUSE_NUMBER} 원문 보기` })
    expect(clauseButton).toHaveTextContent(/^M-\d{2}$/)
    await user.click(clauseButton)
    const dialog = await screen.findByRole('dialog')
    expect(await within(dialog).findByText(clause.body)).toBeInTheDocument()
    expect(within(dialog).getByText(CLAUSE_NUMBER)).toBeInTheDocument()
    expect(within(dialog).getByText(clause.title)).toBeInTheDocument()
    expect(within(dialog).getByText(SYNTHETIC)).toBeInTheDocument()
    await user.click(within(dialog).getByRole('button', { name: '닫기' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())

    /* ---------------- SC-4 ---------------- */
    await openTab(user, '초안')
    const ticket = await findDraftCard(TICKET_CARD)
    // SC-4 ① 티켓 초안의 아홉 칸 (심각도 제안은 근거 칸과 함께)
    for (const label of ['제목', '증상', '재현 단서', '심각도 제안', '심각도 근거']) {
      expect(within(ticket).getByLabelText(label)).toBeInTheDocument()
    }
    const locked = within(ticket).getByRole('group', { name: '자동으로 채워지는 칸' })
    for (const label of ['영향 버전', '전후 건수', '대표 글', '관련 가능성이 있는 업데이트 항목', '근거 조항']) {
      expect(within(locked).getByText(label)).toBeInTheDocument()
    }
    expect(within(ticket).getByLabelText('증상')).toHaveValue(ticketFixture.editable.symptom)
    // 긴급도와 심각도는 다른 이름으로 따로 보인다
    expect(within(ticket).getByLabelText('심각도 제안')).toHaveValue('HIGH')
    expect(within(await headerOf()).getByText('긴급 높음')).toBeInTheDocument()

    // SC-4 ④ 승인 전 이슈 상태는 화면 머리에서 "열림" (이슈 목록 행도 "열림"인 것은 위에서 확인)
    expect(within(await headerOf()).getByText(STATUS_OPEN)).toBeInTheDocument()
    expect(screen.queryByText(RECORD_TICKET)).toBeNull()
    expect(screen.queryByText(STATUS_TICKET_APPROVED)).toBeNull()
    expect(screen.queryByText(RECORD_QUESTION)).toBeNull()

    // SC-4 ② 증상 칸을 고치고 승인 → "티켓 생성됨"과 승인 시각, 기록에 고친 본문
    const symptom = within(ticket).getByLabelText('증상')
    await user.clear(symptom)
    await user.type(symptom, EDITED_SYMPTOM)
    await user.click(within(ticket).getByRole('button', { name: '수정 후 승인' }))
    const ticketRecord = await within(ticket).findByRole('group', { name: RECORD_TICKET })
    expect(within(ticketRecord).getByText(RECORD_TICKET)).toBeInTheDocument()
    expect(within(ticketRecord).getByText(/^승인 시각 \d{4}-\d{2}-\d{2} \d{2}:\d{2}$/)).toBeInTheDocument()
    expect(within(ticketRecord).getByText(EDITED_SYMPTOM)).toBeInTheDocument()
    expect(within(ticketRecord).queryByText(ticketFixture.editable.symptom)).toBeNull()

    // SC-4 ④ 티켓 승인 뒤 화면 머리와 이슈 목록 행 모두 "티켓 승인됨"
    await waitFor(async () => expect(within(await headerOf()).getByText(STATUS_TICKET_APPROVED)).toBeInTheDocument())
    // 확인 질문은 아직 승인 전이므로 "기록됨"이 없다
    expect(screen.queryByText(RECORD_QUESTION)).toBeNull()
    // 화면 머리의 뒤로 링크 "이슈"로 목록에 돌아간다
    await user.click(detail().getByRole('link', { name: '이슈' }))
    const cardAfter = await findIssueCard()
    await waitFor(() => expect(within(cardAfter).getByText(STATUS_TICKET_APPROVED)).toBeInTheDocument())

    // SC-4 ③ 확인 질문 초안도 보이고 승인하면 "기록됨" (이슈 행을 다시 열고 초안 탭으로)
    await user.click(cardAfter)
    await openTab(user, '초안')
    expect(screen.queryByText(RECORD_QUESTION)).toBeNull()
    const question = await findDraftCard(QUESTION_CARD)
    expect(within(question).getByLabelText('본문')).toBeInTheDocument()
    await user.click(within(question).getByRole('button', { name: '승인' }))
    const questionRecord = await within(question).findByRole('group', { name: RECORD_QUESTION })
    expect(within(questionRecord).getByText(RECORD_QUESTION)).toBeInTheDocument()

    // SC-4 ⑤ 같은 storage로 새 QueryClient·새 가짜 api를 만들어 같은 주소를 다시 연다(새로 고침)
    cleanup()
    restore?.()
    open(`/apps/${PACKAGE_ID}/issues/${ISSUE_ID}`, undefined, { storage })
    await openTab(user, '초안')

    const ticketAgain = await drafts().findByRole('article', { name: TICKET_CARD })
    const ticketRecordAgain = await within(ticketAgain).findByRole('group', { name: RECORD_TICKET })
    expect(within(ticketRecordAgain).getByText(EDITED_SYMPTOM)).toBeInTheDocument()
    const questionAgain = await drafts().findByRole('article', { name: QUESTION_CARD })
    expect(await within(questionAgain).findByRole('group', { name: RECORD_QUESTION })).toBeInTheDocument()
    expect(within(await headerOf()).getByText(STATUS_TICKET_APPROVED)).toBeInTheDocument()
    // 승인 뒤에는 다시 결정할 버튼이 없다
    expect(within(ticketAgain).queryByRole('button', { name: /승인|반려/ })).toBeNull()
    // 이슈 목록 행도 새로 고침 뒤 "티켓 승인됨"
    await user.click(menuLink('이슈'))
    const cardAgain = await findIssueCard()
    expect(within(cardAgain).getByText(STATUS_TICKET_APPROVED)).toBeInTheDocument()
  })
})

describe('SC-3 ③ 빠진 정보 숫자를 누르면 그 글 목록이 그 건수로 열린다', () => {
  it('숫자·그려진 글 줄·total·주소·요청 인자가 맞고, 필터를 풀면 전체 목록으로 돌아온다', async () => {
    const user = userEvent.setup()
    const calls: (IssuePostsQuery | undefined)[] = []
    let lastPage: PostPage | undefined
    let search = ''
    open(
      `/apps/${PACKAGE_ID}/issues/${ISSUE_ID}`,
      (api) => ({
        ...api,
        getIssuePosts: async (issueId, query) => {
          calls.push(query)
          const data = await api.getIssuePosts(issueId, query)
          lastPage = data
          return data
        },
      }),
      { onLocation: (_path, s) => (search = s) },
    )

    /** 목록 구역에 그려진 글 줄 수: 서버가 준 발췌문이 그려진 횟수의 합 */
    const renderedRows = (section: HTMLElement, items: PostPage['items']) => {
      let count = 0
      for (const excerpt of new Set(items.map((p) => p.excerpt))) {
        count += within(section).queryAllByText(excerpt, { exact: false }).length
      }
      return count
    }

    // 처음: 전체 목록(필터 없음)
    await openTab(user, '묶인 글')
    const all = await sectionOf(BOUND_ALL)
    expect(new URLSearchParams(search).has('missing')).toBe(false)
    expect(calls.at(-1)?.missingInfoKey).toBeUndefined()
    const allPage = lastPage!
    expect(allPage.total).toBe(14)
    expect(renderedRows(all, allPage.items)).toBe(allPage.items.length)
    expect(within(all).getByText(`1–${allPage.items.length} / 전체 ${allPage.total}건`)).toBeInTheDocument()

    // 숫자 버튼 12(가짜 데이터 값)를 누른다
    await openTab(user, '다음 할 일')
    const missing = await sectionOf('빠진 정보')
    const row = within(missing).getByText(/기기 정보이\(가\) 필요한 제보/).closest('li') as HTMLElement
    const button = within(row).getByRole('button', { name: MISSING_BUTTON })
    expect(button).toHaveTextContent(/^12건$/)
    await user.click(button)

    // (b) 주소와 요청 인자. 묶인 글 탭으로 넘어가므로 주소에는 tab=posts도 함께 붙는다
    await waitFor(() =>
      expect(Object.fromEntries(new URLSearchParams(search))).toEqual({ tab: 'posts', missing: 'DEVICE' }),
    )
    await waitFor(() => expect(calls.at(-1)).toMatchObject({ missingInfoKey: 'DEVICE' }))

    // (a) 버튼 숫자 = total 표시 = 화면에 그려진 글 줄 수(첫 쪽)
    const filtered = await sectionOf(BOUND_MISSING)
    const page = lastPage!
    expect(page.total).toBe(12)
    expect(page.items.length).toBe(12)
    expect(renderedRows(filtered, page.items)).toBe(12)
    expect(within(filtered).getByText('1–12 / 전체 12건')).toBeInTheDocument()
    expect(within(filtered).getByText("'기기 정보' 미확인 글만 보는 중")).toBeInTheDocument()

    // (c) 필터를 풀면 전체 목록으로 돌아온다
    await user.click(within(filtered).getByRole('button', { name: '전체 보기' }))
    const back = await sectionOf(BOUND_ALL)
    expect(Object.fromEntries(new URLSearchParams(search))).toEqual({ tab: 'posts' })
    expect(calls.at(-1)?.missingInfoKey).toBeUndefined()
    expect(lastPage!.total).toBe(14)
    expect(renderedRows(back, lastPage!.items)).toBe(lastPage!.items.length)
    expect(within(back).queryByText("'기기 정보' 미확인 글만 보는 중")).toBeNull()
  })
})

describe('화면은 서버 순서를 지킨다 (다시 정렬하지 않음)', () => {
  it('getTimeline의 한 업데이트 안 이슈 순서를 뒤집어 주면 화면도 뒤집힌 순서', async () => {
    let served: string[] = []
    let natural: string[] = []
    open(`/apps/${PACKAGE_ID}`, (api) => ({
      ...api,
      getTimeline: async (packageId: string): Promise<Timeline> => {
        const data = await api.getTimeline(packageId)
        // 3.1.0에는 이슈가 하나뿐이라, 모든 업데이트의 이슈를 3.1.0 한 곳에 모은 뒤 뒤집는다
        const all = data.updates.flatMap((u) => u.issues)
        natural = all.map((i) => i.title)
        const reversed = [...all].reverse()
        served = reversed.map((i) => i.title)
        for (const update of data.updates) update.issues = update.label === '3.1.0' ? reversed : []
        return data
      },
    }))
    const update = await screen.findByRole('article', { name: UPDATE_310 })
    const links = within(update).getAllByRole('link')
    // 전제: 뒤집은 순서가 원래 순서와 다르다
    expect(served.length).toBeGreaterThan(1)
    expect(served).not.toEqual(natural)
    const rendered = links.map((link) => served.find((title) => link.textContent?.includes(title)))
    expect(rendered).toEqual(served)
  })

  it('getIssuePosts 응답 순서를 뒤집어 주면 묶인 글 목록도 뒤집힌 순서', async () => {
    let natural: string[] = []
    let served: string[] = []
    open(`/apps/${PACKAGE_ID}/issues/${ISSUE_ID}?tab=posts`, (api) => ({
      ...api,
      getIssuePosts: async (issueId, query): Promise<PostPage> => {
        const data = await api.getIssuePosts(issueId, query)
        natural = data.items.map((p) => p.excerpt)
        data.items = [...data.items].reverse()
        served = data.items.map((p) => p.excerpt)
        return data
      },
    }))
    const section = await sectionOf(BOUND_ALL)
    expect(served.length).toBeGreaterThan(1)
    expect(served).not.toEqual(natural)
    // 서버가 준 순서대로 본문 발췌가 나타나는지 앞에서부터 차례로 찾는다
    const text = section.textContent ?? ''
    let cursor = 0
    for (const excerpt of served) {
      const at = text.indexOf(excerpt, cursor)
      expect(at, `순서가 어긋난 글: ${excerpt}`).toBeGreaterThanOrEqual(0)
      cursor = at + excerpt.length
    }
  })
})
