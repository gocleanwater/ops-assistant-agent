// 시연 장면 SC-2(새 글 묶기)와 SC-5(업데이트 전 준비 카드)를 앱 전체에서 순서대로 누르는 화면 시나리오 테스트.
// 함께: "처음으로 되돌리기" 뒤 처음 방문과 같은지, 재생으로 건수가 바뀐 뒤 초안 승인(409 포함)이 여러 화면에 걸쳐 맞는지.
// 통과 조건: docs/planning/01-requirements.md 3장. 기대 숫자는 src/api/mock/fixtures.ts와 가짜 서버가 내는 값이다.

import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it } from 'vitest'
import type { ApiClient } from '@/api/client'
import { PACKAGE_ID, RUN_LABEL } from '@/api/mock/fixtures'
import { createMemoryStorage, createRunGate, renderApp, type RenderAppOptions } from './renderApp'

/* 화면 이름 */
const TIMELINE_REGION = '업데이트 타임라인'
const PROCESS_REGION = '처리 과정'
const PENDING_REGION = '새 글 넣기'
const STEPS_LIST = '처리 단계'
const RESULT_GROUP = '재생 결과'
const DETAIL_REGION = '이슈 상세'
const DRAFTS_REGION = '초안과 승인'
const PREP_CARD_REGION = '준비 카드'
const PREP_ITEM_REGION = '사전 확인 요청과 답변 템플릿'
const BASIS_REGION = '근거 이슈'
const HOLDS_REGION = '보류함'
const UPDATE_310 = '업데이트 3.1.0'
const PLANNED_UPDATE = '업데이트 3.3.0 (예정)'
const TICKET_CARD = '개발팀 티켓 초안'

/* 화면 문구 (문서·화면 상수 그대로) */
const PLAY = '넣기'
const REPLAY = '다시 보기'
const REGISTER = '릴리스 노트 등록'
const RUNNING = '재생 중…'
const PROCESS_EMPTY = '새 글을 넣으면 처리 과정이 여기에 쌓입니다.'
const ISSUE_LINK = '이슈 보기'
const SYNTHETIC = '데모용 가상 데이터'
const SAVED_RUN = '저장된 실행 재생'
const STATUS_OPEN = '열림'
const DRAFT_PENDING = '승인 대기'
const RECORD_TICKET = '티켓 생성됨'
const READY = '준비됨'
const REQUEST_RECORDED = '요청 기록됨'
const PAST_ISSUE = '지난 이슈'
const NO_BASIS = '근거 없음: 일반 점검'
const NO_PAST_ISSUE = '지난 이슈 기록 없음'
const NO_LINKED_CHANGE = '연결한 변경 없음'
const LINKED_POSSIBILITY = '관련 가능성'
const BACK_TO_CARD = '준비 카드로 돌아가기'
const RESET = '처음으로 되돌리기'
const RESET_RUN = '되돌리기'
const NO_SELECTION = '이슈를 고르면 여기에 상세가 보입니다'
const COUNTS_CHANGED = /건수가 바뀌었습니다/

/* 가짜 데이터의 실제 값 */
const ISSUE_001 = '타이틀 복귀 오류'
const ISSUE_002 = '시간 갱신 실패'
const ISSUE_001_ID = 'ISS-001'
const PLANNED_UPDATE_ID = 'UPD-livly-3.3.0'
const Q021_TEXT = /GLL 들어가면 튕겨요/
const Q022_TEXT = /시간 갱신 실패라고/
const Q021_ID = 'Q-021'
const Q021_REASON = /^이유: 유료 구역\(GLL\)에 들어가면 타이틀로 돌아간다는/
const Q022_REASON = /^이유: 앱을 켠 뒤 시간 갱신에서 넘어가지 않는다는/
const POST_STEP_NAMES = ['유형 판단', '후보 검색', '묶기 판단', '이슈 갱신', '영향 판단']
const PREP_STEP_NAMES = ['릴리스 노트 읽기', '지난 이슈 찾기', '근거 고르기', '카드 만들기']
const JP_LINE = 'JP 전 0/23 → 후 10/28 · 증가'
const ISSUE_001_COUNTS_BEFORE = '실제 리뷰 12건 · 가상 문의 2건'
const ISSUE_001_COUNTS_AFTER = '실제 리뷰 12건 · 가상 문의 3건'
const BOUND_AFTER_Q021 = '묶인 글 15건'
const FIRST_ITEM = '유료 구역 신규 이벤트'
const SECOND_ITEM = '상점 화면 디자인 변경'
const EVIDENCE = '실제 리뷰 12건'
const PRE_CHECK = /출시 전에 유료 구역\(GLL\) 진입 경로/
const HOLD_POST_ID = 'R-00402'
/** user.type은 '['를 키 이름으로 읽으므로 대괄호 없이 쓴다 */
const EDITED_TITLE = '3.1.0 GLL 진입 직후 타이틀로 돌아감(고친 제목)'

/** 가짜 서버는 UUID 형식의 방문자 ID만 받는다. 장면마다 다른 방문자 */
const VISITOR_SC2 = '00000000-0000-4000-8000-0000000000b1'
const VISITOR_SC5 = '00000000-0000-4000-8000-0000000000b2'
const VISITOR_RESET = '00000000-0000-4000-8000-0000000000b3'
const VISITOR_409_A = '00000000-0000-4000-8000-0000000000b4'
const VISITOR_409_B = '00000000-0000-4000-8000-0000000000b5'

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
})

/** 새 저장소(처음 방문)로 앱을 연다. 재생 단계 사이 간격은 0 */
function open(
  path: string,
  visitorId: string,
  override?: (api: ApiClient) => ApiClient,
  options: RenderAppOptions = {},
) {
  const result = renderApp(path, override, {
    storage: createMemoryStorage(),
    getVisitorId: () => visitorId,
    mockOptions: { stepGapMs: 0 },
    ...options,
  })
  restore = result.restore
  return result
}

const timeline = () => within(screen.getByRole('complementary', { name: TIMELINE_REGION }))
const processRegion = () => within(screen.getByRole('region', { name: PROCESS_REGION }))
const detail = () => within(screen.getByRole('region', { name: DETAIL_REGION }))
const drafts = () => within(screen.getByRole('region', { name: DRAFTS_REGION }))
const prepCenter = () => within(screen.getByRole('region', { name: PREP_CARD_REGION }))
const prepRight = () => within(screen.getByRole('region', { name: PREP_ITEM_REGION }))

/** 준비 카드 화면이 그려질 때까지 기다린 뒤 가운데 단의 항목 덩어리를 찾는다 */
async function findPrepItem(title: string) {
  const center = within(await screen.findByRole('region', { name: PREP_CARD_REGION }))
  return center.findByRole('article', { name: title })
}

/** 타임라인의 이슈 카드(링크). 타임라인이 그려질 때까지 기다린다 */
async function findIssueCard(title: string) {
  await screen.findByRole('article', { name: UPDATE_310 })
  return timeline().getByRole('link', { name: new RegExp(title) })
}

/** 이슈 카드의 마켓별 건수 줄 글자 */
function countLineTexts(scope: HTMLElement): string[] {
  return within(scope)
    .getAllByRole('listitem')
    .map((li) => li.textContent ?? '')
}

function pendingButton(text: RegExp): HTMLElement {
  const row = within(screen.getByRole('region', { name: PENDING_REGION }))
    .getAllByRole('listitem')
    .find((li) => text.test(li.textContent ?? ''))
  if (!row) throw new Error(`재생 대기 글을 찾지 못했습니다: ${text}`)
  return within(row).getByRole('button')
}

function stepLines(): string[] {
  const list = processRegion().getByRole('list', { name: STEPS_LIST })
  return within(list)
    .getAllByRole('listitem')
    .map((li) => li.textContent ?? '')
}

async function findResult() {
  return within(await processRegion().findByRole('group', { name: RESULT_GROUP }))
}

/** 도착한 단계 줄: "1. 유형 판단 — 요약" */
function expectArrived(line: string, index: number, names: string[]) {
  expect(line.startsWith(`${index + 1}. ${names[index]} — `)).toBe(true)
}

/** 아직 오지 않은 단계 줄: 번호와 이름만, 요약(—)이 없다 */
function expectWaiting(line: string, index: number, names: string[]) {
  expect(line).toBe(`${index + 1}. ${names[index]}`)
}

/** 준비 카드 항목 덩어리 안의 소구역(h4 제목) */
function subSection(block: HTMLElement, title: string) {
  return within(within(block).getByRole('heading', { name: title }).closest('section') as HTMLElement)
}

async function findTicketCard() {
  const card = await drafts().findByRole('article', { name: TICKET_CARD })
  await within(card).findByRole('button', { name: /승인/ })
  return card
}

describe('시연 SC-2 새 글 묶기 (처음 방문부터 순서대로)', () => {
  it('두 글을 넣으면 다섯 단계가 쌓이고, 각자 맞는 이슈에 이유와 함께 붙는다', async () => {
    const user = userEvent.setup()
    const gate = createRunGate()
    open('/', VISITOR_SC2, gate.wrap)

    const card = await findIssueCard(ISSUE_001)
    const countsBefore = countLineTexts(card)
    expect(countsBefore[0]).toBe(JP_LINE)
    expect(within(card).getByText('문의 2건')).toBeInTheDocument()
    expect(processRegion().getByText(PROCESS_EMPTY)).toBeInTheDocument()
    const issue002Before = within(timeline().getByRole('link', { name: new RegExp(ISSUE_002) })).getByText(/^문의 \d+건$/)
      .textContent
    expect(issue002Before).toBe('문의 1건')

    // SC-2 ① "넣기" → 단계가 하나씩 도착하도록 스트림을 붙잡는다
    gate.hold()
    expect(pendingButton(Q021_TEXT)).toHaveTextContent(PLAY)
    await user.click(pendingButton(Q021_TEXT))
    // 시작 이벤트와 두 단계가 서버에서 나올 때까지 기다린다
    await waitFor(() => expect(gate.pending()).toBeGreaterThanOrEqual(3))

    gate.release(1)
    // SC-2 ⑤ 재생 중에는 "저장된 실행 재생"이 들어간 표시가 보인다
    expect(processRegion().getByText(RUN_LABEL)).toHaveTextContent(SAVED_RUN)
    expect(processRegion().getByText(RUNNING)).toBeInTheDocument()
    stepLines().forEach((line, index) => expectWaiting(line, index, POST_STEP_NAMES))

    // SC-2 ① 중간 상태: 두 단계만 왔을 때 나머지 세 단계는 아직 결과가 없다
    gate.release(2)
    let lines = stepLines()
    expect(lines).toHaveLength(5)
    expectArrived(lines[0], 0, POST_STEP_NAMES)
    expectArrived(lines[1], 1, POST_STEP_NAMES)
    for (const index of [2, 3, 4]) expectWaiting(lines[index], index, POST_STEP_NAMES)
    expect(processRegion().queryByRole('group', { name: RESULT_GROUP })).toBeNull()
    expect(processRegion().getByText(RUNNING)).toBeInTheDocument()
    expect(processRegion().getByText(RUN_LABEL)).toBeInTheDocument()
    // 재생 중에는 다른 넣기와 릴리스 노트 등록도 잠긴다
    expect(pendingButton(Q021_TEXT)).toBeDisabled()
    expect(pendingButton(Q022_TEXT)).toBeDisabled()

    gate.release(1)
    lines = stepLines()
    for (const index of [0, 1, 2]) expectArrived(lines[index], index, POST_STEP_NAMES)
    for (const index of [3, 4]) expectWaiting(lines[index], index, POST_STEP_NAMES)

    gate.releaseAll()
    const result = await findResult()
    // SC-2 ① 다섯 단계가 순서대로 모두 쌓였다
    lines = stepLines()
    expect(lines).toHaveLength(5)
    lines.forEach((line, index) => expectArrived(line, index, POST_STEP_NAMES))
    expect(processRegion().queryByText(RUNNING)).toBeNull()

    // SC-2 ② 한국어 문의가 '타이틀 복귀 오류' 이슈에 붙었고 이유가 남는다
    expect(result.getByText(`'${ISSUE_001}' 이슈에 붙였습니다`, { exact: false })).toBeInTheDocument()
    expect(result.getByText(Q021_REASON)).toBeInTheDocument()

    // SC-2 ④ 그 이슈의 가상 문의 건수가 2 → 3, JP 전후 건수 줄은 글자까지 그대로
    await waitFor(async () => expect(within(await findIssueCard(ISSUE_001)).getByText('문의 3건')).toBeInTheDocument())
    expect(countLineTexts(await findIssueCard(ISSUE_001))).toEqual(countsBefore)
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent(REPLAY))

    // SC-2 ② 결과의 이슈 링크로 들어가면 그 이슈 글 목록에 한국어 문의가 "데모용 가상 데이터" 배지와 함께 있다
    await user.click(result.getByRole('link', { name: ISSUE_LINK }))
    expect(await detail().findByText(ISSUE_001_COUNTS_AFTER)).toBeInTheDocument()
    const posts = (await detail().findByRole('heading', { name: BOUND_AFTER_Q021 })).closest('section') as HTMLElement
    const excerpt = within(posts).getByText(Q021_TEXT)
    expect(within(excerpt.parentElement as HTMLElement).getByText(SYNTHETIC)).toBeInTheDocument()

    // SC-2 ③ 둘째 글을 넣으면 '시간 갱신 실패' 이슈에 붙고 이유가 남는다
    await user.click(pendingButton(Q022_TEXT))
    await waitFor(() =>
      expect(processRegion().getByText(`'${ISSUE_002}' 이슈에 붙였습니다`, { exact: false })).toBeInTheDocument(),
    )
    const second = await findResult()
    expect(second.getByText(Q022_REASON)).toBeInTheDocument()
    stepLines().forEach((line, index) => expectArrived(line, index, POST_STEP_NAMES))
    await waitFor(() =>
      expect(
        within(timeline().getByRole('link', { name: new RegExp(ISSUE_002) })).getByText('문의 2건'),
      ).toBeInTheDocument(),
    )
    // '타이틀 복귀 오류'의 건수는 그대로
    const cardAfter = await findIssueCard(ISSUE_001)
    expect(within(cardAfter).getByText('문의 3건')).toBeInTheDocument()
    expect(countLineTexts(cardAfter)).toEqual(countsBefore)
    expect(detail().getByText(ISSUE_001_COUNTS_AFTER)).toBeInTheDocument()
  })
})

describe('시연 SC-5 업데이트 전 준비 카드 (새 방문자, 티켓 승인 없이)', () => {
  it('릴리스 노트 등록 → 네 단계 재생 → 준비 카드의 근거·세 구역·승인, 재생한 방문자의 건수 구분', async () => {
    const user = userEvent.setup()
    const gate = createRunGate()
    open('/', VISITOR_SC5, gate.wrap)

    // SC-1 카드의 처음 값(⑧에서 비교)
    const card = await findIssueCard(ISSUE_001)
    const sc1Counts = countLineTexts(card)
    expect(sc1Counts[0]).toBe(JP_LINE)
    expect(within(card).getByText('문의 2건')).toBeInTheDocument()
    // SC-5 ⑦ 이 방문자는 SC-4의 티켓을 승인하지 않았다
    expect(within(card).getByText(STATUS_OPEN)).toBeInTheDocument()

    const planned = screen.getByRole('article', { name: PLANNED_UPDATE })
    expect(within(planned).queryByRole('link', { name: PREP_CARD_REGION })).toBeNull()

    gate.hold()
    await user.click(within(planned).getByRole('button', { name: REGISTER }))
    await waitFor(() => expect(gate.pending()).toBeGreaterThanOrEqual(2))
    gate.release(2)
    // 재생 중 표시와 네 단계 중 첫 단계만 도착한 상태
    expect(processRegion().getByText(RUN_LABEL)).toHaveTextContent(SAVED_RUN)
    let lines = stepLines()
    expect(lines).toHaveLength(4)
    expectArrived(lines[0], 0, PREP_STEP_NAMES)
    for (const index of [1, 2, 3]) expectWaiting(lines[index], index, PREP_STEP_NAMES)
    expect(screen.queryByRole('region', { name: PREP_CARD_REGION })).toBeNull()
    gate.releaseAll()

    // 끝나면 준비 카드 화면으로 간다
    const firstBlock = await findPrepItem(FIRST_ITEM)
    lines = stepLines()
    expect(lines).toHaveLength(4)
    lines.forEach((line, index) => expectArrived(line, index, PREP_STEP_NAMES))

    // SC-5 ① 변경 항목 두 개가 각각 카드 항목으로(서버 순서)
    const items = prepCenter().getAllByRole('article')
    expect(items.map((item) => item.getAttribute('aria-label'))).toEqual([FIRST_ITEM, SECOND_ITEM])

    // SC-5 ② 첫 항목은 관측한 사실 / 연결한 변경 / 이번 조치 세 구역
    const observed = subSection(firstBlock, '관측한 사실')
    expect(observed.getByText(EVIDENCE)).toBeInTheDocument()
    const linked = subSection(firstBlock, '연결한 변경')
    expect(linked.getByText(LINKED_POSSIBILITY)).toBeInTheDocument()
    expect(linked.getByText(SYNTHETIC)).toBeInTheDocument()
    const action = subSection(firstBlock, '이번 조치')
    expect(action.getByText(PRE_CHECK)).toBeInTheDocument()
    expect(action.getByText(/한국어 · 일본어/)).toBeInTheDocument()

    // SC-5 ⑧ 근거 건수는 SC-1 카드의 처음 값(리뷰 전후 건수, 가상 문의 2건)과 같다
    expect(countLineTexts(observed.getByRole('list'))).toEqual(sc1Counts)
    expect(observed.getByText('가상 문의 2건')).toBeInTheDocument()

    // SC-5 ③ 근거는 "지난 이슈"이고 '타이틀 복귀 오류'를 가리킨다. '시간 갱신 실패'는 근거에 없다
    expect(within(firstBlock).getByText(PAST_ISSUE)).toBeInTheDocument()
    const basisLink = observed.getByRole('link', { name: ISSUE_001 })
    expect(basisLink).toHaveAttribute(
      'href',
      `/apps/${PACKAGE_ID}/basis-issues/${ISSUE_001_ID}?from=${PLANNED_UPDATE_ID}`,
    )
    expect(prepCenter().queryByText(new RegExp(ISSUE_002))).toBeNull()

    // SC-5 ④ 근거를 누르면 그 이슈 카드와 건수가 열리고, 준비 카드로 돌아온다
    await user.click(basisLink)
    const basis = within(await screen.findByRole('region', { name: BASIS_REGION }))
    expect(await basis.findByRole('heading', { level: 2, name: ISSUE_001 })).toBeInTheDocument()
    expect(await basis.findByText(ISSUE_001_COUNTS_BEFORE)).toBeInTheDocument()
    expect(basis.getAllByText(/JP 전 0\/23 → 후 10\/28/).length).toBeGreaterThan(0)
    await user.click(basis.getByRole('link', { name: BACK_TO_CARD }))
    const firstAgain = await findPrepItem(FIRST_ITEM)

    // SC-5 ⑤ 둘째 항목은 "근거 없음: 일반 점검", 지난 이슈가 붙어 있지 않다
    const secondBlock = prepCenter().getByRole('article', { name: SECOND_ITEM })
    expect(within(secondBlock).getByText(NO_BASIS)).toBeInTheDocument()
    expect(subSection(secondBlock, '관측한 사실').getByText(NO_PAST_ISSUE)).toBeInTheDocument()
    expect(subSection(secondBlock, '연결한 변경').getByText(NO_LINKED_CHANGE)).toBeInTheDocument()
    expect(within(secondBlock).queryByRole('link')).toBeNull()

    // SC-5 ⑥ 승인 전에는 "준비됨"·"요청 기록됨"이 어디에도 없다
    expect(screen.queryByText(READY)).toBeNull()
    expect(screen.queryByText(REQUEST_RECORDED)).toBeNull()
    const panel = await prepRight().findByRole('article', { name: FIRST_ITEM })
    await user.click(within(panel).getByRole('button', { name: '승인' }))
    // 항목을 승인하면 "준비됨", 사전 확인 요청에는 "요청 기록됨"
    const actionAfter = subSection(firstAgain, '이번 조치')
    expect(await actionAfter.findByText(READY)).toBeInTheDocument()
    expect(actionAfter.getByText(REQUEST_RECORDED)).toBeInTheDocument()
    // 둘째 항목은 아직 승인 전
    expect(within(prepCenter().getByRole('article', { name: SECOND_ITEM })).queryByText(READY)).toBeNull()

    // SC-5 ⑧ 같은 방문자가 Q-021을 재생하면 "근거 기준 가상 문의 2건 · 현재 3건"으로 구분된다
    await user.click(pendingButton(Q021_TEXT))
    await findResult()
    const observedAfter = subSection(prepCenter().getByRole('article', { name: FIRST_ITEM }), '관측한 사실')
    expect(await observedAfter.findByText('근거 기준 가상 문의 2건 · 현재 3건')).toBeInTheDocument()
    // 리뷰 전후 건수는 근거 기준 그대로
    expect(countLineTexts(observedAfter.getByRole('list'))).toEqual(sc1Counts)
  })
})

describe('처음으로 되돌리기', () => {
  it('재생·옮기기·승인·등록 뒤 되돌리면 처음 방문과 같다', async () => {
    const user = userEvent.setup()
    open('/', VISITOR_RESET)

    const card = await findIssueCard(ISSUE_001)
    expect(within(card).getByText('문의 2건')).toBeInTheDocument()
    const aside = screen.getByRole('complementary', { name: TIMELINE_REGION })
    const firstVisitText = aside.textContent
    const holdsLink = timeline().getByRole('link', { name: /^보류: / })
    const holdsText = holdsLink.textContent

    // 재생
    await user.click(pendingButton(Q021_TEXT))
    await findResult()
    await waitFor(async () => expect(within(await findIssueCard(ISSUE_001)).getByText('문의 3건')).toBeInTheDocument())

    // 옮기기: 보류 글 하나를 '타이틀 복귀 오류'로
    await user.click(holdsLink)
    const holds = within(await screen.findByRole('region', { name: HOLDS_REGION }))
    await user.click(await holds.findByRole('button', { name: `글 ${HOLD_POST_ID} 옮기기` }))
    const dialog = await screen.findByRole('dialog')
    await user.click(await within(dialog).findByRole('radio', { name: new RegExp(ISSUE_001) }))
    await user.click(within(dialog).getByRole('button', { name: '확정' }))
    await waitFor(() => expect(timeline().getByRole('link', { name: /^보류: / }).textContent).not.toBe(holdsText))

    // 승인: 티켓 초안
    await user.click(await findIssueCard(ISSUE_001))
    const ticket = await findTicketCard()
    await user.click(within(ticket).getByRole('button', { name: '승인' }))
    expect(await within(ticket).findByRole('group', { name: RECORD_TICKET })).toBeInTheDocument()

    // 등록: 릴리스 노트 → 준비 카드에서 항목 하나 승인
    await user.click(within(screen.getByRole('article', { name: PLANNED_UPDATE })).getByRole('button', { name: REGISTER }))
    await findPrepItem(FIRST_ITEM)
    const panel = await prepRight().findByRole('article', { name: FIRST_ITEM })
    await user.click(within(panel).getByRole('button', { name: '승인' }))
    expect(await prepCenter().findByText(READY)).toBeInTheDocument()

    // 되돌리기
    await user.click(screen.getByRole('button', { name: RESET }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: RESET_RUN }))
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(await screen.findByText(NO_SELECTION)).toBeInTheDocument()

    // 처음 방문과 같다: 문의 2건, "넣기", 보류 건수, "릴리스 노트 등록", 비어 있는 처리 과정
    await waitFor(async () => expect(within(await findIssueCard(ISSUE_001)).getByText('문의 2건')).toBeInTheDocument())
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent(PLAY))
    expect(pendingButton(Q022_TEXT)).toHaveTextContent(PLAY)
    await waitFor(() => expect(timeline().getByRole('link', { name: /^보류: / }).textContent).toBe(holdsText))
    expect(
      within(screen.getByRole('article', { name: PLANNED_UPDATE })).getByRole('button', { name: REGISTER }),
    ).toBeEnabled()
    await waitFor(() => expect(processRegion().getByText(PROCESS_EMPTY)).toBeInTheDocument())
    expect(processRegion().queryByRole('list', { name: STEPS_LIST })).toBeNull()
    expect(processRegion().queryByText(RUN_LABEL)).toBeNull()
    // 타임라인 단 전체 글자가 처음 방문과 같다
    await waitFor(() => expect(screen.getByRole('complementary', { name: TIMELINE_REGION }).textContent).toBe(firstVisitText))

    // 초안은 다시 "승인 대기", 승인 기록이 없다
    await user.click(await findIssueCard(ISSUE_001))
    const ticketAgain = await findTicketCard()
    expect(within(ticketAgain).getByText(DRAFT_PENDING)).toBeInTheDocument()
    expect(within(ticketAgain).queryByRole('group', { name: RECORD_TICKET })).toBeNull()
    expect(screen.queryByText(READY)).toBeNull()
  })
})

describe('재생으로 건수가 바뀐 뒤 초안 승인 (여러 화면)', () => {
  it('제목을 고친 채 넣기로 그 이슈에 글을 붙이면 초안이 다시 불려 오고, 고친 제목으로 409 없이 승인된다', async () => {
    const user = userEvent.setup()
    let draftFetches = 0
    open(`/apps/${PACKAGE_ID}/issues/${ISSUE_001_ID}`, VISITOR_409_A, (api) => ({
      ...api,
      getDraft: (draftId) => {
        draftFetches += 1
        return api.getDraft(draftId)
      },
    }))

    expect(await detail().findByText(ISSUE_001_COUNTS_BEFORE)).toBeInTheDocument()
    const ticket = await findTicketCard()
    const title = within(ticket).getByLabelText('제목')
    await user.clear(title)
    await user.type(title, EDITED_TITLE)
    const fetchesBefore = draftFetches

    await user.click(pendingButton(Q021_TEXT))
    await findResult()

    // 재생 완료가 초안과 이슈를 다시 불러온다: 새 건수, 고친 제목은 그대로
    expect(await detail().findByText(ISSUE_001_COUNTS_AFTER)).toBeInTheDocument()
    await waitFor(() => expect(draftFetches).toBeGreaterThan(fetchesBefore))
    const ticketAfter = await findTicketCard()
    expect(within(ticketAfter).getByLabelText('제목')).toHaveValue(EDITED_TITLE)
    const approve = within(ticketAfter).getByRole('button', { name: '수정 후 승인' })
    await waitFor(() => expect(approve).toBeEnabled())

    await user.click(approve)
    const record = await within(ticketAfter).findByRole('group', { name: RECORD_TICKET })
    expect(within(record).getByText(EDITED_TITLE)).toBeInTheDocument()
    expect(screen.queryByText(COUNTS_CHANGED)).toBeNull()
  })

  it('화면 밖에서 재생해 건수만 바뀌면 승인 → "건수가 바뀌었습니다" → 다시 승인 성공', async () => {
    const user = userEvent.setup()
    let uiApi: ApiClient | undefined
    open(`/apps/${PACKAGE_ID}/issues/${ISSUE_001_ID}`, VISITOR_409_B, (api) => {
      uiApi = api
      return api
    })

    expect(await detail().findByText(ISSUE_001_COUNTS_BEFORE)).toBeInTheDocument()
    const ticket = await findTicketCard()
    const title = within(ticket).getByLabelText('제목')
    await user.clear(title)
    await user.type(title, EDITED_TITLE)

    // 화면의 재생 흐름(무효화)을 거치지 않고 가짜 api로 직접 재생한다
    await act(async () => {
      const api = uiApi!
      const { runId } = await api.playPendingPost(Q021_ID)
      await new Promise<void>((resolve, reject) => {
        api.subscribeRun(runId, {
          onCompleted: () => resolve(),
          onFailed: (event) => reject(new Error(event.message)),
          onDisconnected: () => reject(new Error('끊김')),
        })
      })
    })
    // 화면은 아직 옛 건수
    expect(detail().getByText(ISSUE_001_COUNTS_BEFORE)).toBeInTheDocument()

    await user.click(within(ticket).getByRole('button', { name: '수정 후 승인' }))
    expect(await within(ticket).findByText(COUNTS_CHANGED)).toBeInTheDocument()
    expect(within(ticket).queryByRole('group', { name: RECORD_TICKET })).toBeNull()

    // 훅이 초안과 이슈를 다시 불러온다. 고친 제목은 남는다
    expect(await detail().findByText(ISSUE_001_COUNTS_AFTER)).toBeInTheDocument()
    const ticketAfter = await findTicketCard()
    expect(within(ticketAfter).getByLabelText('제목')).toHaveValue(EDITED_TITLE)
    const approve = within(ticketAfter).getByRole('button', { name: '수정 후 승인' })
    await waitFor(() => expect(approve).toBeEnabled())

    await user.click(approve)
    const record = await within(ticketAfter).findByRole('group', { name: RECORD_TICKET })
    expect(within(record).getByText(EDITED_TITLE)).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByText(COUNTS_CHANGED)).toBeNull())
  })
})
