// 준비 카드 화면과 근거 이슈 화면 (SC-5 ①~⑥·⑧). 가짜 api로 돌린다.
// 릴리스 노트 등록과 Q-021 재생은 가짜 api의 registerReleaseNote·playPendingPost + subscribeRun을 끝까지 돌려 준비한다.
// 기대 값은 src/api/mock/fixtures.ts와 가짜 서버가 내는 값이다.

import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Outlet, MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { setApiForTest } from '@/api'
import type { ApiClient } from '@/api/client'
import { createMockApi } from '@/api/mock/mockApi'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import type { PrepCardItemDecisionRequest } from '@/api/types'
import {
  APP_PATTERN,
  BASIS_ISSUE_SEGMENT,
  ISSUE_SEGMENT,
  PREP_CARD_SEGMENT,
  prepCardPath,
} from '@/app/paths'
import { AppShell } from '@/app/AppShell'
import { createMemoryStorage } from '@/test/renderApp'
import { BasisIssueRoute } from './BasisIssueRoute'
import { PrepCardRoute } from './PrepCardRoute'

/* 가짜 데이터의 실제 값 */
const UPDATE_ID = 'UPD-livly-3.3.0'
const FIRST_TITLE = '유료 구역 신규 이벤트'
const SECOND_TITLE = '상점 화면 디자인 변경'
const BASIS_ISSUE_TITLE = '타이틀 복귀 오류'
const OTHER_ISSUE_TITLE = '시간 갱신 실패'
const JP_LINE = 'JP 전 0/23 → 후 10/28 · 증가'
const JP_PREFIX = 'JP 전 0/23 → 후 10/28'
const LINKED_TITLE = 'GLL 무료 체험 이벤트 시작'
const REPLAY_POST_ID = 'Q-021'
const ITEM_PARAM_PATH = (itemId: string) => `${prepCardPath(PACKAGE_ID, UPDATE_ID)}?item=${itemId}`
const FIRST_ITEM_PATH = ITEM_PARAM_PATH('PCI-001')
const SECOND_ITEM_PATH = ITEM_PARAM_PATH('PCI-002')
/** 가짜 서버는 UUID 형식의 방문자 ID만 받는다 */
const VISITOR_ID = '00000000-0000-4000-8000-0000000000b5'

/* 화면 문구 */
const CENTER = '준비 카드'
const RIGHT = '사전 확인 요청과 답변 템플릿'
const BASIS_CENTER = '근거 이슈'
const READY = '준비됨'
const REQUEST_RECORDED = '요청 기록됨'
const SYNTHETIC = '데모용 가상 데이터'
const FIXED_NOTICE =
  '근거 기준 시각의 내용입니다. 수집함에서 넣은 글과 글 옮기기를 반영하지 않은 고정 데이터 기준입니다.'

function Layout() {
  return (
    <div>
      <Outlet />
    </div>
  )
}

function IssuePlaceholder() {
  return <p>현재 이슈 화면</p>
}

let restore: (() => void) | undefined
afterEach(() => {
  cleanup()
  restore?.()
  restore = undefined
})

function newApi(storage: Storage): ApiClient {
  return createMockApi({
    latencyMs: 0,
    stepGapMs: 0,
    storage,
    getVisitorId: () => VISITOR_ID,
  })
}

function runToEnd(api: ApiClient, runId: string): Promise<void> {
  return new Promise((resolve, reject) => {
    api.subscribeRun(runId, {
      onCompleted: () => resolve(),
      onFailed: (event) => reject(new Error(event.message)),
      onDisconnected: () => reject(new Error('disconnected')),
    })
  })
}

async function register(api: ApiClient) {
  const { runId } = await api.registerReleaseNote(UPDATE_ID)
  await runToEnd(api, runId)
}

async function replayInquiry(api: ApiClient) {
  const { runId } = await api.playPendingPost(REPLAY_POST_ID)
  await runToEnd(api, runId)
}

/** 보류 글 R-00402(2026-11-16, JP, 근거 이슈의 전 기간)를 근거 이슈로 옮긴다 */
const MOVED_HOLD_POST_ID = 'R-00402'
const BASIS_ISSUE_ID = 'ISS-001'

async function moveHoldToBasisIssue(api: ApiClient) {
  await api.movePost(MOVED_HOLD_POST_ID, { target: 'ISSUE', issueId: BASIS_ISSUE_ID })
}

interface Setup {
  registered?: boolean
  replayed?: boolean
  moved?: boolean
  override?: (api: ApiClient) => ApiClient
  path?: string
  /** 실제 화면 틀(AppShell)로 그린다. 화면이 바뀔 때 스크롤·초점 처리를 검사할 때 쓴다 */
  shell?: boolean
}

async function open({ registered = true, replayed = false, moved = false, override, path, shell = false }: Setup = {}) {
  const storage = createMemoryStorage()
  const base = newApi(storage)
  if (registered) await register(base)
  if (replayed) await replayInquiry(base)
  if (moved) await moveHoldToBasisIssue(base)
  const api = override ? override(base) : base
  restore = setApiForTest(api)
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const utils = render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path ?? prepCardPath(PACKAGE_ID, UPDATE_ID)]}>
        <Routes>
          <Route path={APP_PATTERN} element={shell ? <AppShell /> : <Layout />}>
            <Route path={PREP_CARD_SEGMENT} element={<PrepCardRoute />} />
            <Route path={BASIS_ISSUE_SEGMENT} element={<BasisIssueRoute />} />
            <Route path={ISSUE_SEGMENT} element={<IssuePlaceholder />} />
          </Route>
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
  // 항목 화면은 카드를 받아야 그려진다. 결정 영역이 나올 때까지 기다린다
  if (path?.includes('?item=PCI-00')) await screen.findByRole('region', { name: RIGHT })
  return { ...utils, api }
}

const center = () => within(screen.getByRole('region', { name: CENTER }))
const right = () => within(screen.getByRole('region', { name: RIGHT }))

async function itemBlock(title: string) {
  return within(await center().findByRole('article', { name: title }))
}

function subSection(block: ReturnType<typeof within>, title: string) {
  return within(block.getByRole('heading', { name: title }).closest('section') as HTMLElement)
}

describe('준비 카드 등록 전', () => {
  it('등록 안내만 보이고 등록 요청을 보내지 않는다', async () => {
    const registerSpy = vi.fn()
    await open({
      registered: false,
      override: (api) => ({ ...api, registerReleaseNote: registerSpy }),
    })
    expect(
      await center().findByText(
        "아직 릴리스 노트를 등록하지 않았습니다. 준비 카드 목록에서 '릴리스 노트 등록'을 눌러 주세요.",
      ),
    ).toBeInTheDocument()
    expect(center().queryByRole('article')).toBeNull()
    expect(registerSpy).not.toHaveBeenCalled()
  })
})

describe('준비 카드 (SC-5)', () => {
  it('① 항목 목록: 두 항목이 서버 순서대로 행으로, 머리에 이름·상태·기준 시각·가상 배지. 첫 항목을 저절로 고르지 않는다', async () => {
    await open()
    const list = within(await center().findByRole('list', { name: '변경 항목' }))
    const rows = list.getAllByRole('listitem')
    expect(rows).toHaveLength(2)
    expect(rows[0]).toHaveTextContent(FIRST_TITLE)
    expect(rows[1]).toHaveTextContent(SECOND_TITLE)
    expect(screen.getByRole('heading', { level: 1, name: '3.3.0 (예정)' })).toBeInTheDocument()
    expect(screen.getByText('진행 중')).toBeInTheDocument()
    expect(screen.getByText(/^근거 기준 시각 \d{4}-\d{2}-\d{2} \d{2}:\d{2}$/)).toBeInTheDocument()
    expect(screen.getByText(SYNTHETIC)).toBeInTheDocument()
    // 항목 화면의 내용은 목록에 없다
    expect(screen.queryByRole('article')).toBeNull()
    expect(screen.queryByRole('region', { name: RIGHT })).toBeNull()
    expect(screen.queryByLabelText('답변 템플릿(한국어)')).toBeNull()
  })

  it('① "근거 없음" 항목도 목록에서 근거 있는 항목과 똑같이 보이고, 행마다 결정 상태가 있다', async () => {
    await open()
    const list = within(await center().findByRole('list', { name: '변경 항목' }))
    const [first, second] = list.getAllByRole('listitem')
    expect(within(first).getByText('지난 이슈')).toBeInTheDocument()
    expect(within(second).getByText('근거 없음: 일반 점검')).toBeInTheDocument()
    expect(within(first).getByText('승인 대기')).toBeInTheDocument()
    expect(within(second).getByText('승인 대기')).toBeInTheDocument()
    expect(within(second).getByRole('link')).toHaveAttribute(
      'href',
      `/apps/${PACKAGE_ID}/updates/${UPDATE_ID}/prep-card?item=PCI-002`,
    )
  })

  it('목록 → 항목 → 목록: 행을 누르면 그 항목 화면(목록으로 링크), 목록으로를 누르면 목록', async () => {
    const user = userEvent.setup()
    await open()
    const list = within(await center().findByRole('list', { name: '변경 항목' }))
    await user.click(list.getByRole('link', { name: new RegExp(SECOND_TITLE) }))

    expect(await screen.findByRole('heading', { level: 1, name: SECOND_TITLE })).toBeInTheDocument()
    expect(await center().findByRole('article', { name: SECOND_TITLE })).toBeInTheDocument()
    expect(await right().findByRole('article', { name: SECOND_TITLE })).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: '변경 항목' })).toBeNull()
    expect(screen.queryByRole('button', { name: '모두 승인' })).toBeNull()
    expect(screen.queryByRole('article', { name: FIRST_TITLE })).toBeNull()

    await user.click(screen.getByRole('link', { name: '목록으로' }))
    const back = within(await center().findByRole('list', { name: '변경 항목' }))
    expect(back.getAllByRole('listitem')).toHaveLength(2)
    expect(screen.queryByRole('article')).toBeNull()
    expect(screen.getByRole('button', { name: '모두 승인' })).toBeInTheDocument()
  })

  it('목록 → 항목 → 목록: 화면이 바뀔 때마다 새 화면 제목(h1)에 초점이 간다', async () => {
    const user = userEvent.setup()
    await open({ shell: true })
    const list = within(await center().findByRole('list', { name: '변경 항목' }))
    await user.click(list.getByRole('link', { name: new RegExp(SECOND_TITLE) }))
    const itemTitle = await screen.findByRole('heading', { level: 1, name: SECOND_TITLE })
    await waitFor(() => expect(itemTitle).toHaveFocus())

    await user.click(screen.getByRole('link', { name: '목록으로' }))
    const listTitle = await screen.findByRole('heading', { level: 1, name: '3.3.0 (예정)' })
    await waitFor(() => expect(listTitle).toHaveFocus())
  })

  it('주소의 ?item이 카드에 없는 항목이면 목록을 보인다', async () => {
    await open({ path: ITEM_PARAM_PATH('PCI-999') })
    expect(await center().findByRole('list', { name: '변경 항목' })).toBeInTheDocument()
    expect(screen.queryByRole('article')).toBeNull()
  })

  it('② 첫 항목은 관측한 사실·연결한 변경·이번 조치 세 구역, 아래에 한국어·일본어 템플릿 입력란', async () => {
    await open({ path: FIRST_ITEM_PATH })
    const block = await itemBlock(FIRST_TITLE)
    const observed = subSection(block, '관측한 사실')
    expect(observed.getByText('실제 리뷰 12건')).toBeInTheDocument()
    expect(observed.getAllByRole('listitem')[0]).toHaveTextContent(JP_LINE)
    expect(observed.getByText('가상 문의 2건')).toBeInTheDocument()
    expect(observed.getByText(/기준 업데이트: 3\.1\.0 \(기준일 11-17 · 추정 출시일\(첫 리뷰 기준\)\)/)).toBeInTheDocument()

    const linked = subSection(block, '연결한 변경')
    expect(linked.getByText(`3.1.0의 ${LINKED_TITLE}`)).toBeInTheDocument()
    expect(linked.getByText('관련 가능성')).toBeInTheDocument()
    expect(linked.getByText(SYNTHETIC)).toBeInTheDocument()

    const action = subSection(block, '이번 조치')
    expect(action.getByText(/출시 전에 유료 구역\(GLL\) 진입 경로/)).toBeInTheDocument()
    expect(action.getByText(/한국어 · 일본어/)).toBeInTheDocument()

    const panel = within(await right().findByRole('article', { name: FIRST_TITLE }))
    expect((panel.getByLabelText('답변 템플릿(한국어)') as HTMLTextAreaElement).value).toContain(
      '불편을 드려 죄송합니다',
    )
    expect((panel.getByLabelText('답변 템플릿(일본어)') as HTMLTextAreaElement).value).toContain(
      'ご不便をおかけして',
    )
    expect(panel.getByLabelText('일본어 템플릿의 한국어 번역')).toBeInTheDocument()
    expect(panel.getByLabelText('사전 확인 요청')).toBeInTheDocument()
    expect(panel.getByLabelText('감시 항목')).toBeInTheDocument()
    expect(panel.getByLabelText('예상 문의(한 줄에 하나씩)')).toHaveValue(
      [
        '유료 구역에 들어가면 타이틀 화면으로 돌아가요.',
        '이벤트 아이템을 받지 못했어요.',
        '이벤트 공간에서 다음 방으로 넘어가면 오류가 나요.',
        '오류 때문에 이벤트에 못 들어갔는데 기간을 늘려 주나요?',
      ].join('\n'),
    )
  })

  it('③ 근거는 "지난 이슈"이고 타이틀 복귀 오류를 가리킨다. 시간 갱신 실패는 없다', async () => {
    await open({ path: FIRST_ITEM_PATH })
    const block = await itemBlock(FIRST_TITLE)
    expect(block.getByText('지난 이슈')).toBeInTheDocument()
    const link = block.getByRole('link', { name: BASIS_ISSUE_TITLE })
    expect(link).toHaveAttribute(
      'href',
      `/apps/${PACKAGE_ID}/basis-issues/ISS-001?from=${UPDATE_ID}`,
    )
    expect(screen.queryByText(new RegExp(OTHER_ISSUE_TITLE))).toBeNull()
  })

  it('④ 근거 이슈를 누르면 근거 기준 이슈 화면: 제목, 전후 건수, 고정 기준 안내, 돌아가기', async () => {
    const user = userEvent.setup()
    await open({ path: FIRST_ITEM_PATH })
    const block = await itemBlock(FIRST_TITLE)
    await user.click(block.getByRole('link', { name: BASIS_ISSUE_TITLE }))

    const basis = within(await screen.findByRole('region', { name: BASIS_CENTER }))
    expect(basis.getByText(FIXED_NOTICE)).toBeInTheDocument()
    expect(await basis.findByRole('heading', { name: BASIS_ISSUE_TITLE })).toBeInTheDocument()
    expect(basis.getByText(new RegExp(JP_PREFIX))).toBeInTheDocument()
    expect(basis.getByText('실제 리뷰 12건 · 가상 문의 2건')).toBeInTheDocument()
    expect(basis.getByRole('link', { name: '현재 이슈 보기' })).toHaveAttribute(
      'href',
      `/apps/${PACKAGE_ID}/issues/ISS-001`,
    )
    expect(basis.getByText('근거 기준 보기에서는 초안을 결정하지 않습니다.')).toBeInTheDocument()
    expect(basis.queryByRole('button', { name: /옮기기/ })).toBeNull()
    // 돌아가기는 화면 위쪽 뒤로 링크 하나다(같은 곳으로 가는 버튼을 또 두지 않는다)
    expect(screen.getAllByRole('link', { name: '준비 카드로 돌아가기' })).toHaveLength(1)

    await user.click(screen.getByRole('link', { name: '준비 카드로 돌아가기' }))
    // 돌아가면 그 업데이트의 준비 카드 항목 목록이다
    expect(await center().findByRole('list', { name: '변경 항목' })).toBeInTheDocument()
  })

  it('④ 근거 이슈 화면 위쪽에도 준비 카드로 가는 뒤로 링크가 있다', async () => {
    await open({ path: `/apps/${PACKAGE_ID}/basis-issues/ISS-001?from=${UPDATE_ID}` })
    expect(await screen.findByRole('link', { name: '준비 카드로 돌아가기' })).toHaveAttribute(
      'href',
      `/apps/${PACKAGE_ID}/updates/${UPDATE_ID}/prep-card`,
    )
  })

  it('④ from이 없으면 돌아가기 링크를 그리지 않는다', async () => {
    await open({ path: `/apps/${PACKAGE_ID}/basis-issues/ISS-001` })
    const basis = within(await screen.findByRole('region', { name: BASIS_CENTER }))
    expect(await basis.findByRole('heading', { name: BASIS_ISSUE_TITLE })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '준비 카드로 돌아가기' })).toBeNull()
    // 뒤로 링크는 준비 카드 목록으로 간다
    expect(screen.getByRole('link', { name: '준비 카드' })).toHaveAttribute('href', `/apps/${PACKAGE_ID}/prep-cards`)
  })

  it('⑤ 둘째 항목은 "근거 없음: 일반 점검", 지난 이슈 기록 없음, 연결한 변경 없음', async () => {
    await open({ path: SECOND_ITEM_PATH })
    const block = await itemBlock(SECOND_TITLE)
    expect(block.getByText('근거 없음: 일반 점검')).toBeInTheDocument()
    expect(subSection(block, '관측한 사실').getByText('지난 이슈 기록 없음')).toBeInTheDocument()
    expect(subSection(block, '연결한 변경').getByText('연결한 변경 없음')).toBeInTheDocument()
    expect(block.queryByRole('link')).toBeNull()
  })

  it('⑥ 승인 전에는 "준비됨"·"요청 기록됨"이 없고, 승인 뒤 둘 다 보인다. 모두 승인 뒤 카드 상태 "준비됨"', async () => {
    const user = userEvent.setup()
    await open({ path: FIRST_ITEM_PATH })
    await itemBlock(FIRST_TITLE)
    await right().findByRole('article', { name: FIRST_TITLE })
    expect(document.body.textContent).not.toContain(READY)
    expect(document.body.textContent).not.toContain(REQUEST_RECORDED)

    await user.click(right().getByRole('button', { name: '승인' }))
    const action = subSection(await itemBlock(FIRST_TITLE), '이번 조치')
    expect(await action.findByText(READY)).toBeInTheDocument()
    expect(action.getByText(REQUEST_RECORDED)).toBeInTheDocument()
    const panel = within(right().getByRole('article', { name: FIRST_TITLE }))
    expect(panel.getByText(READY)).toBeInTheDocument()
    expect(panel.getByText(REQUEST_RECORDED)).toBeInTheDocument()
    expect((await itemBlock(FIRST_TITLE)).getByText('승인됨')).toBeInTheDocument()
    expect(panel.getByText(/^승인 시각 /)).toBeInTheDocument()
    expect(panel.queryByLabelText('감시 항목')).toBeNull()

    // 목록: 한 항목만 승인했으니 카드는 아직 진행 중, 그 행만 승인됨
    await user.click(screen.getByRole('link', { name: '목록으로' }))
    const list = within(await center().findByRole('list', { name: '변경 항목' }))
    const [first, second] = list.getAllByRole('listitem')
    expect(within(first).getByText('승인됨')).toBeInTheDocument()
    expect(within(second).getByText('승인 대기')).toBeInTheDocument()
    expect(screen.getByText('진행 중')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: '모두 승인' }))
    const dialog = within(screen.getByRole('dialog', { name: '모두 승인' }))
    expect(dialog.getByText('아직 결정하지 않은 항목을 모두 고치지 않고 승인합니다.')).toBeInTheDocument()
    await user.click(dialog.getByRole('button', { name: '승인하기' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(await screen.findByText(READY)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '모두 승인' })).toBeDisabled()
    const after = within(screen.getByRole('list', { name: '변경 항목' })).getAllByRole('listitem')
    expect(within(after[1]).getByText('승인됨')).toBeInTheDocument()

    await user.click(within(after[1]).getByRole('link'))
    const second2 = subSection(await itemBlock(SECOND_TITLE), '이번 조치')
    expect(await second2.findByText(READY)).toBeInTheDocument()
  })

  it('⑧ Q-021을 재생한 방문자에게는 근거 기준과 현재 문의 건수가 구분돼 보이고, 근거 이슈 화면은 고정 기준', async () => {
    const user = userEvent.setup()
    await open({ replayed: true, path: FIRST_ITEM_PATH })
    const block = await itemBlock(FIRST_TITLE)
    const observed = subSection(block, '관측한 사실')
    expect(observed.getByText('근거 기준 가상 문의 2건 · 현재 3건')).toBeInTheDocument()
    // 리뷰 건수는 그대로라 마켓 비교 줄은 없다
    expect(observed.queryByText(/정정 뒤 현재/)).toBeNull()
    expect(observed.getAllByRole('listitem')[0]).toHaveTextContent(JP_LINE)

    await user.click(block.getByRole('link', { name: BASIS_ISSUE_TITLE }))
    const basis = within(await screen.findByRole('region', { name: BASIS_CENTER }))
    expect(await basis.findByText('실제 리뷰 12건 · 가상 문의 2건')).toBeInTheDocument()
  })

  it('⑧ 전 기간 글을 근거 이슈로 옮긴 방문자에게는 마켓 비교 줄이 보인다(후 기간이 같아도)', async () => {
    await open({ moved: true, path: FIRST_ITEM_PATH })
    const observed = subSection(await itemBlock(FIRST_TITLE), '관측한 사실')
    // 근거 기준 줄은 그대로 보인다
    expect(observed.getAllByRole('listitem')[0]).toHaveTextContent(JP_LINE)
    // 현재 값(전 1/23)이 근거 기준(전 0/23)과 다르므로 구분해 보여 준다
    expect(
      observed.getByText('JP 근거 기준 전 0/23 → 후 10/28 · 증가 · 정정 뒤 현재 전 1/23 → 후 10/28 · 증가'),
    ).toBeInTheDocument()
  })

  it('⑧ 재생하지 않은 방문자에게는 구분 줄이 없다', async () => {
    await open({ path: FIRST_ITEM_PATH })
    const observed = subSection(await itemBlock(FIRST_TITLE), '관측한 사실')
    expect(observed.getByText('가상 문의 2건')).toBeInTheDocument()
    expect(observed.queryByText(/근거 기준 가상 문의/)).toBeNull()
  })
})

describe('준비 카드 항목 결정', () => {
  function spyDecide() {
    const calls: { itemId: string; request: PrepCardItemDecisionRequest }[] = []
    const override = (api: ApiClient): ApiClient => ({
      ...api,
      decidePrepCardItem: (itemId, request) => {
        calls.push({ itemId, request })
        return api.decidePrepCardItem(itemId, request)
      },
    })
    return { calls, override }
  }

  it('요청에 countsVersion이 없고 editable에는 고친 칸만 들어간다. 기록에 고친 본문이 남는다', async () => {
    const user = userEvent.setup()
    const { calls, override } = spyDecide()
    await open({ override, path: FIRST_ITEM_PATH })
    const panel = within(await right().findByRole('article', { name: FIRST_TITLE }))
    const watch = panel.getByLabelText('감시 항목')
    await user.clear(watch)
    await user.type(watch, '고친 감시 항목')
    const inquiries = panel.getByLabelText('예상 문의(한 줄에 하나씩)')
    await user.type(inquiries, '\n\n  새 문의  \n')
    await user.click(panel.getByRole('button', { name: '수정 후 승인' }))

    await waitFor(() => expect(calls).toHaveLength(1))
    const { itemId, request } = calls[0]
    expect(itemId).toBe('PCI-001')
    expect(request).not.toHaveProperty('countsVersion')
    expect(request.action).toBe('APPROVE')
    expect(request.editable).toEqual({
      watchItem: '고친 감시 항목',
      expectedInquiries: [
        '유료 구역에 들어가면 타이틀 화면으로 돌아가요.',
        '이벤트 아이템을 받지 못했어요.',
        '이벤트 공간에서 다음 방으로 넘어가면 오류가 나요.',
        '오류 때문에 이벤트에 못 들어갔는데 기간을 늘려 주나요?',
        '새 문의',
      ],
    })

    const after = within(await right().findByRole('article', { name: FIRST_TITLE }))
    expect(await after.findByText('수정 후 승인')).toBeInTheDocument()
    expect(after.getByText('고친 감시 항목')).toBeInTheDocument()
    expect(after.getByText('새 문의')).toBeInTheDocument()
  })

  it('고치지 않고 승인하면 editable이 비어 있다', async () => {
    const user = userEvent.setup()
    const { calls, override } = spyDecide()
    await open({ override, path: FIRST_ITEM_PATH })
    const panel = within(await right().findByRole('article', { name: FIRST_TITLE }))
    // 빈 줄만 더하면 줄 단위 배열이 같아 고친 칸이 아니다
    await user.type(panel.getByLabelText('예상 문의(한 줄에 하나씩)'), '\n\n')
    await user.click(panel.getByRole('button', { name: '승인' }))
    await waitFor(() => expect(calls).toHaveLength(1))
    expect(calls[0].request.editable).toEqual({})
  })

  it('반려 사유 검증: 사유 없으면 막고, 기타는 글이 필요하다', async () => {
    const user = userEvent.setup()
    const { calls, override } = spyDecide()
    await open({ override, path: FIRST_ITEM_PATH })
    const panel = within(await right().findByRole('article', { name: FIRST_TITLE }))
    await user.click(panel.getByRole('button', { name: '반려' }))
    const confirm = panel.getByRole('button', { name: '반려 확정' })
    expect(confirm).toBeDisabled()
    expect(panel.getByText('반려 사유를 골라 주세요.')).toBeInTheDocument()

    const select = panel.getByLabelText('반려 사유')
    await waitFor(() => expect(within(select).getByRole('option', { name: '기타' })).toBeInTheDocument())
    await user.selectOptions(select, 'OTHER')
    expect(panel.getByText('기타 사유를 적어 주세요.')).toBeInTheDocument()
    expect(panel.getByRole('button', { name: '반려 확정' })).toBeDisabled()
    await user.type(panel.getByLabelText('기타 사유'), '이번 출시에서 빠짐')
    await user.click(panel.getByRole('button', { name: '반려 확정' }))

    await waitFor(() => expect(calls).toHaveLength(1))
    expect(calls[0].request).toEqual({
      action: 'REJECT',
      rejectReasonCode: 'OTHER',
      rejectReasonText: '이번 출시에서 빠짐',
    })
    const after = within(right().getByRole('article', { name: FIRST_TITLE }))
    expect(await after.findByRole('group', { name: '반려됨' })).toHaveTextContent('반려 사유: 기타')
    expect(after.getByText('이번 출시에서 빠짐')).toBeInTheDocument()
    // 반려는 다시 결정할 수 있다
    expect(after.getByRole('button', { name: '승인' })).toBeEnabled()
    expect(document.body.textContent).not.toContain(READY)
  })

  it('연타해도 결정 요청은 한 번만 간다', async () => {
    let release: () => void = () => {}
    const gate = new Promise<void>((resolve) => {
      release = resolve
    })
    const decide = vi.fn()
    await open({
      path: FIRST_ITEM_PATH,
      override: (api) => ({
        ...api,
        decidePrepCardItem: async (itemId, request) => {
          decide(itemId, request)
          await gate
          return api.decidePrepCardItem(itemId, request)
        },
      }),
    })
    const panel = within(await right().findByRole('article', { name: FIRST_TITLE }))
    const approve = panel.getByRole('button', { name: '승인' })
    act(() => {
      approve.click()
      approve.click()
      approve.click()
    })
    fireEvent.click(approve)
    await waitFor(() => expect(decide).toHaveBeenCalledTimes(1))
    await act(async () => {
      release()
      await gate
    })
    expect(await within(right().getByRole('article', { name: FIRST_TITLE })).findByText(READY)).toBeInTheDocument()
    expect(decide).toHaveBeenCalledTimes(1)
  })

  it('409 ALREADY_DECIDED면 "이미 승인된 항목입니다."', async () => {
    const user = userEvent.setup()
    // 다른 탭에서 먼저 승인한 상황: 화면이 카드를 받은 뒤 서버에서 승인한다
    await open({
      path: FIRST_ITEM_PATH,
      override: (api) => ({
        ...api,
        decidePrepCardItem: async (itemId, request) => {
          await api.decidePrepCardItem(itemId, { action: 'APPROVE' })
          return api.decidePrepCardItem(itemId, request)
        },
      }),
    })
    const panel = within(await right().findByRole('article', { name: FIRST_TITLE }))
    await user.click(panel.getByRole('button', { name: '승인' }))
    const after = within(right().getByRole('article', { name: FIRST_TITLE }))
    expect(await after.findByText('이미 승인된 항목입니다.')).toBeInTheDocument()
    expect(await after.findByText(READY)).toBeInTheDocument()
  })
})

describe('준비 카드: 기준 업데이트가 없는 근거', () => {
  it('observed.baseUpdate가 null이면 "기준 업데이트 없음"을 보여 준다', async () => {
    await open({
      path: FIRST_ITEM_PATH,
      override: (api) => ({
        ...api,
        getPrepCard: async (updateId) => {
          const card = await api.getPrepCard(updateId)
          if (!card.registered) return card
          return {
            ...card,
            items: card.items.map((item) =>
              item.observed
                ? { ...item, observed: { ...item.observed, baseUpdate: null, counts: [], currentCounts: [] } }
                : item,
            ),
          }
        },
      }),
    })
    const observed = subSection(await itemBlock(FIRST_TITLE), '관측한 사실')
    expect(observed.getByText('기준 업데이트 없음')).toBeInTheDocument()
    expect(observed.getByRole('link', { name: BASIS_ISSUE_TITLE })).toBeInTheDocument()
  })
})

describe('준비 카드: 저장하지 않은 수정', () => {
  function spyApproveAll() {
    const calls: string[] = []
    const override = (api: ApiClient): ApiClient => ({
      ...api,
      approveAllPrepCard: (cardId) => {
        calls.push(cardId)
        return api.approveAllPrepCard(cardId)
      },
    })
    return { calls, override }
  }

  it('항목을 고치고 목록에 다녀와도 고친 글이 남아 있다', async () => {
    const user = userEvent.setup()
    await open({ path: FIRST_ITEM_PATH })
    const watch = within(await right().findByRole('article', { name: FIRST_TITLE })).getByLabelText('감시 항목')
    await user.clear(watch)
    await user.type(watch, '고친 감시 항목')

    await user.click(screen.getByRole('link', { name: '목록으로' }))
    const list = within(await center().findByRole('list', { name: '변경 항목' }))
    await user.click(list.getByRole('link', { name: new RegExp(FIRST_TITLE) }))

    const panel = within(await right().findByRole('article', { name: FIRST_TITLE }))
    expect(panel.getByLabelText('감시 항목')).toHaveValue('고친 감시 항목')
    expect(panel.getByRole('button', { name: '수정 후 승인' })).toBeInTheDocument()
  })

  it('고친 항목이 남아 있으면 "모두 승인"을 막고 어느 항목인지 알려 준다', async () => {
    const user = userEvent.setup()
    const { calls, override } = spyApproveAll()
    await open({ path: FIRST_ITEM_PATH, override })
    const watch = within(await right().findByRole('article', { name: FIRST_TITLE })).getByLabelText('감시 항목')
    await user.type(watch, ' 추가')
    await user.click(screen.getByRole('link', { name: '목록으로' }))
    await center().findByRole('list', { name: '변경 항목' })

    await user.click(screen.getByRole('button', { name: '모두 승인' }))
    const dialog = within(screen.getByRole('dialog', { name: '모두 승인' }))
    expect(dialog.getByRole('alert')).toHaveTextContent('고친 내용이 남아 있는 항목이 있습니다')
    expect(dialog.getByRole('alert')).toHaveTextContent(FIRST_TITLE)
    expect(dialog.queryByRole('button', { name: '승인하기' })).toBeNull()
    expect(calls).toHaveLength(0)
  })

  it('고친 글을 원래대로 되돌리면 "모두 승인"을 할 수 있다', async () => {
    const user = userEvent.setup()
    const { calls, override } = spyApproveAll()
    await open({ path: FIRST_ITEM_PATH, override })
    const watch = within(await right().findByRole('article', { name: FIRST_TITLE })).getByLabelText('감시 항목')
    await user.type(watch, '가')
    await user.type(watch, '{Backspace}')
    await user.click(screen.getByRole('link', { name: '목록으로' }))
    await center().findByRole('list', { name: '변경 항목' })

    await user.click(screen.getByRole('button', { name: '모두 승인' }))
    const dialog = within(screen.getByRole('dialog', { name: '모두 승인' }))
    await user.click(dialog.getByRole('button', { name: '승인하기' }))
    await waitFor(() => expect(calls).toHaveLength(1))
  })
})

describe('준비 카드: 일본어 템플릿', () => {
  const WARNING = '원문을 고쳤습니다. 번역도 확인해 주세요'

  it('일본어 템플릿 입력란에는 lang="ja"가 붙는다', async () => {
    await open({ path: FIRST_ITEM_PATH })
    const panel = within(await right().findByRole('article', { name: FIRST_TITLE }))
    expect(panel.getByLabelText('답변 템플릿(일본어)')).toHaveAttribute('lang', 'ja')
    expect(panel.getByLabelText('답변 템플릿(한국어)')).not.toHaveAttribute('lang')
  })

  it('일본어만 고치면 번역 칸 옆에 확인 안내가 보이고, 번역도 고치면 사라진다. 승인은 막지 않는다', async () => {
    const user = userEvent.setup()
    await open({ path: FIRST_ITEM_PATH })
    const panel = within(await right().findByRole('article', { name: FIRST_TITLE }))
    expect(panel.queryByText(WARNING)).toBeNull()

    await user.type(panel.getByLabelText('답변 템플릿(일본어)'), 'です')
    expect(panel.getByText(WARNING)).toBeInTheDocument()
    expect(panel.getByRole('button', { name: '수정 후 승인' })).toBeEnabled()

    await user.type(panel.getByLabelText('일본어 템플릿의 한국어 번역'), ' 입니다')
    expect(panel.queryByText(WARNING)).toBeNull()
  })
})

