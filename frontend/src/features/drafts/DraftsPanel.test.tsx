import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { setApiForTest } from '@/api'
import { playPendingPost, subscribeRun } from '@/api/hooks'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { createMockApi } from '@/api/mock/mockApi'
import type { DecisionRequest } from '@/api/types'
import { createMemoryStorage } from '@/test/renderApp'
import { DraftsPanel } from './DraftsPanel'

const ISSUE_ID = 'ISS-001'
const TICKET = '개발팀 티켓 초안'
const QUESTION = '확인 질문 초안'
/** 가짜 서버는 UUID 형식의 방문자 ID만 받는다 */
const VISITOR_ID = '00000000-0000-4000-8000-000000000001'

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
})

function setup(storage: Storage = createMemoryStorage(), issueId = ISSUE_ID) {
  const mock = createMockApi({
    latencyMs: 0,
    stepGapMs: 0,
    storage,
    getVisitorId: () => VISITOR_ID,
  })
  const decideSpy = vi.spyOn(mock, 'decideDraft')
  const getDraftSpy = vi.spyOn(mock, 'getDraft')
  restore = setApiForTest(mock)
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const utils = render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <DraftsPanel packageId={PACKAGE_ID} issueId={issueId} />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return { ...utils, mock, decideSpy, getDraftSpy, queryClient, storage }
}

/** 화면 캐시는 건드리지 않고 같은 가짜 api로 Q-021을 끝까지 재생한다 */
async function playQ021() {
  const { runId } = await playPendingPost('Q-021')
  await new Promise<void>((resolve, reject) => {
    subscribeRun(runId, {
      onCompleted: () => resolve(),
      onFailed: (e) => reject(new Error(e.message)),
      onDisconnected: () => reject(new Error('disconnected')),
    })
  })
}

async function findCard(name: string) {
  const card = await screen.findByRole('article', { name })
  // 초안 본문이 다 불려 올 때까지
  await within(card).findByRole('button', { name: /승인/ })
  return card
}

function requestOf(spy: { mock: { calls: unknown[][] } }, index: number): DecisionRequest {
  return spy.mock.calls[index][1] as DecisionRequest
}

describe('티켓 초안 칸 (SC-4 ①)', () => {
  it('아홉 칸의 이름표가 모두 있고 승인 전에는 티켓 생성됨이 없다', async () => {
    setup()
    const card = await findCard(TICKET)
    expect(within(card).getByLabelText('제목')).toBeInTheDocument()
    expect(within(card).getByLabelText('증상')).toBeInTheDocument()
    expect(within(card).getByLabelText('재현 단서')).toBeInTheDocument()
    expect(within(card).getByLabelText('심각도 제안')).toBeInTheDocument()
    expect(within(card).getByLabelText('심각도 근거')).toBeInTheDocument()
    const locked = within(card).getByRole('group', { name: '자동으로 채워지는 칸' })
    for (const label of ['영향 버전', '전후 건수', '대표 글', '관련 가능성이 있는 업데이트 항목', '근거 조항']) {
      expect(within(locked).getByText(label)).toBeInTheDocument()
    }
    // 고정 칸은 입력란이 아니다
    expect(within(locked).queryByRole('textbox')).toBeNull()
    expect(within(locked).getByText('추정 출시일 기준 비교')).toBeInTheDocument()
    expect(within(locked).getByText('GLL 무료 체험 이벤트 시작')).toBeInTheDocument()
    expect(within(locked).getByText(/^JP 전/)).toBeInTheDocument()
    expect(within(card).getByText('승인 대기')).toBeInTheDocument()
    expect(screen.queryByText(/티켓 생성됨/)).toBeNull()
    expect(screen.queryByText(/기록됨/)).toBeNull()
  })

  it('심각도 select의 이름표는 "심각도 제안"이고 긴급도 글자와 섞이지 않는다', async () => {
    setup()
    const card = await findCard(TICKET)
    const select = within(card).getByLabelText('심각도 제안') as HTMLSelectElement
    expect(select.tagName).toBe('SELECT')
    expect(select.value).toBe('HIGH')
    const options = [...select.options].map((o) => o.textContent)
    expect(options).toEqual(['높음', '중간', '낮음'])
    expect(select.parentElement?.textContent).not.toMatch(/긴급/)
  })
})

describe('승인', () => {
  it('제목을 고쳐 수정 후 승인하면 티켓 생성됨과 고친 제목이 기록된다 (SC-4 ②)', async () => {
    const user = userEvent.setup()
    const { decideSpy, mock } = setup()
    const card = await findCard(TICKET)
    const before = await mock.getDraft('DRF-ISS-001-TICKET')

    const title = within(card).getByLabelText('제목')
    await user.clear(title)
    await user.type(title, '고친 제목')
    await user.click(within(card).getByRole('button', { name: '수정 후 승인' }))

    const record = await within(card).findByRole('group', { name: '티켓 생성됨' })
    expect(within(record).getByText('티켓 생성됨')).toBeInTheDocument()
    expect(within(record).getByText('수정 후 승인')).toBeInTheDocument()
    expect(within(record).getByText(/^승인 시각 \d{4}-\d{2}-\d{2} \d{2}:\d{2}$/)).toBeInTheDocument()
    expect(within(record).getByText('고친 제목')).toBeInTheDocument()
    expect(within(record).getByText('승인 당시 건수')).toBeInTheDocument()
    // 승인 뒤에는 입력란과 결정 버튼이 없다
    expect(within(card).queryByLabelText('제목')).toBeNull()
    expect(within(card).queryByRole('button', { name: /승인|반려/ })).toBeNull()

    expect(decideSpy).toHaveBeenCalledTimes(1)
    const request = requestOf(decideSpy, 0)
    expect(request.action).toBe('APPROVE')
    expect(request.editable).toEqual({ title: '고친 제목' })
    expect(request.countsVersion).toBe(before.countsVersion)
  })

  it('승인 버튼을 빠르게 두 번 눌러도 결정 요청은 한 번만 보낸다', async () => {
    const user = userEvent.setup()
    const { decideSpy } = setup()
    const card = await findCard(TICKET)
    await user.dblClick(within(card).getByRole('button', { name: '승인' }))
    await within(card).findByRole('group', { name: '티켓 생성됨' })
    expect(decideSpy).toHaveBeenCalledTimes(1)
  })

  it('고친 칸이 없으면 editable은 빈 객체', async () => {
    const user = userEvent.setup()
    const { decideSpy } = setup()
    const card = await findCard(TICKET)
    await user.click(within(card).getByRole('button', { name: '승인' }))
    await within(card).findByRole('group', { name: '티켓 생성됨' })
    expect(requestOf(decideSpy, 0).editable).toEqual({})
  })

  it('서버가 null로 준 칸에 쳤다 모두 지우면 승인으로 돌아오고 요청에 그 키가 없다', async () => {
    const user = userEvent.setup()
    const { decideSpy, getDraftSpy, mock } = setup()
    getDraftSpy.mockRestore()
    const real = mock.getDraft.bind(mock)
    vi.spyOn(mock, 'getDraft').mockImplementation(async (id: string) => {
      const draft = await real(id)
      if (draft.kind !== 'TICKET') return draft
      return { ...draft, editable: { ...draft.editable, reproHints: null } } as unknown as typeof draft
    })
    const card = await findCard(TICKET)
    const hints = within(card).getByLabelText('재현 단서')
    expect(hints).toHaveValue('')

    await user.type(hints, '단서')
    expect(within(card).getByRole('button', { name: '수정 후 승인' })).toBeInTheDocument()
    await user.clear(hints)
    expect(within(card).queryByRole('button', { name: '수정 후 승인' })).toBeNull()

    await user.click(within(card).getByRole('button', { name: '승인' }))
    await within(card).findByRole('group', { name: '티켓 생성됨' })
    expect(Object.keys(requestOf(decideSpy, 0).editable ?? {})).not.toContain('reproHints')
  })

  it('확인 질문 초안을 승인하면 기록됨 (SC-4 ③)', async () => {
    const user = userEvent.setup()
    setup()
    const card = await findCard(QUESTION)
    expect(within(card).getByLabelText('본문')).toBeInTheDocument()
    expect(within(card).getByText('빠진 정보 요약')).toBeInTheDocument()
    expect(within(card).getAllByText(/: 필요한 제보 \d+건 중 \d+건 미확인$/).length).toBeGreaterThan(0)
    await user.click(within(card).getByRole('button', { name: '승인' }))
    const record = await within(card).findByRole('group', { name: '기록됨' })
    expect(within(record).getByText('기록됨')).toBeInTheDocument()
    expect(within(record).getByText('승인')).toBeInTheDocument()
  })

  it('새 QueryClient와 가짜 api로 다시 그려도 승인 기록이 남는다 (SC-4 ⑤)', async () => {
    const user = userEvent.setup()
    const storage = createMemoryStorage()
    setup(storage)
    const card = await findCard(TICKET)
    await user.click(within(card).getByRole('button', { name: '승인' }))
    await within(card).findByRole('group', { name: '티켓 생성됨' })

    cleanup()
    restore?.()
    setup(storage)
    const again = await screen.findByRole('article', { name: TICKET })
    expect(await within(again).findByRole('group', { name: '티켓 생성됨' })).toBeInTheDocument()
    expect(within(again).getByText('승인됨')).toBeInTheDocument()
  })
})

describe('반려', () => {
  it('사유 없이 확정 불가, 기타는 글 필수, 반려 뒤 반려됨과 사유, 그 뒤 다시 승인', async () => {
    const user = userEvent.setup()
    const { decideSpy } = setup()
    const card = await findCard(TICKET)

    await user.click(within(card).getByRole('button', { name: '반려' }))
    const confirm = within(card).getByRole('button', { name: '반려 확정' })
    expect(confirm).toBeDisabled()
    expect(within(card).getByText('반려 사유를 골라 주세요.')).toBeInTheDocument()

    const reason = within(card).getByLabelText('반려 사유') as HTMLSelectElement
    expect([...reason.options].map((o) => o.textContent)).toEqual([
      '사유를 고르세요',
      '이슈가 다름',
      '근거 부족',
      '내용이 틀림',
      '필요 없음',
      '기타',
    ])
    await user.selectOptions(reason, 'OTHER')
    expect(within(card).getByRole('button', { name: '반려 확정' })).toBeDisabled()
    expect(within(card).getByText('기타 사유를 적어 주세요.')).toBeInTheDocument()

    await user.type(within(card).getByLabelText('기타 사유'), '재현 절차가 다릅니다')
    const enabled = within(card).getByRole('button', { name: '반려 확정' })
    expect(enabled).toBeEnabled()
    await user.click(enabled)

    const record = await within(card).findByRole('group', { name: '반려됨' })
    expect(within(record).getByText('반려 사유: 기타')).toBeInTheDocument()
    expect(within(record).getByText('재현 절차가 다릅니다')).toBeInTheDocument()
    expect(within(record).getByText(/^반려 시각 /)).toBeInTheDocument()
    expect(screen.queryByText(/티켓 생성됨/)).toBeNull()
    const request = requestOf(decideSpy, 0)
    expect(request).toMatchObject({
      action: 'REJECT',
      rejectReasonCode: 'OTHER',
      rejectReasonText: '재현 절차가 다릅니다',
    })

    // 반려 뒤에도 입력란과 승인 버튼이 있다
    expect(within(card).getByLabelText('제목')).toBeInTheDocument()
    await user.click(within(card).getByRole('button', { name: '승인' }))
    expect(await within(card).findByRole('group', { name: '티켓 생성됨' })).toBeInTheDocument()
  })
})

describe('409 건수 변경', () => {
  it('안내를 띄우고 입력을 지키며, 다시 불러온 새 countsVersion으로 다시 승인한다', async () => {
    const user = userEvent.setup()
    const { decideSpy, getDraftSpy } = setup()
    const card = await findCard(TICKET)
    const loadsBefore = getDraftSpy.mock.calls.filter((c) => c[0] === 'DRF-ISS-001-TICKET').length

    await playQ021()

    const title = within(card).getByLabelText('제목')
    await user.clear(title)
    await user.type(title, '고친 제목')
    await user.click(within(card).getByRole('button', { name: '수정 후 승인' }))

    expect(await within(card).findByText('건수가 바뀌었습니다. 다시 확인해 주세요.')).toBeInTheDocument()
    expect(within(card).getByLabelText('제목')).toHaveValue('고친 제목')
    await waitFor(() => {
      const loads = getDraftSpy.mock.calls.filter((c) => c[0] === 'DRF-ISS-001-TICKET').length
      expect(loads).toBeGreaterThan(loadsBefore)
    })
    expect(screen.queryByText(/티켓 생성됨/)).toBeNull()

    const again = within(card).getByRole('button', { name: '수정 후 승인' })
    await waitFor(() => expect(again).toBeEnabled())
    await user.click(again)

    const record = await within(card).findByRole('group', { name: '티켓 생성됨' })
    expect(within(record).getByText('고친 제목')).toBeInTheDocument()
    expect(within(card).queryByText(/건수가 바뀌었습니다/)).toBeNull()
    expect(decideSpy).toHaveBeenCalledTimes(2)
    expect(requestOf(decideSpy, 1).countsVersion).not.toBe(requestOf(decideSpy, 0).countsVersion)
    expect(requestOf(decideSpy, 1).editable).toEqual({ title: '고친 제목' })
  })

  it('승인 뒤 재생으로 문의가 늘면 승인 당시 / 현재를 보여 준다', async () => {
    const user = userEvent.setup()
    const { queryClient } = setup()
    const card = await findCard(TICKET)
    await user.click(within(card).getByRole('button', { name: '승인' }))
    const record = await within(card).findByRole('group', { name: '티켓 생성됨' })
    expect(within(record).queryByText(/승인 당시 \d+건/)).toBeNull()

    await playQ021()
    // 재생 화면이 하는 것처럼 캐시를 다시 불러오게 한다
    await queryClient.invalidateQueries()

    expect(await within(card).findByText('가상 문의 승인 당시 2건 · 현재 3건')).toBeInTheDocument()
    expect(within(card).getByText('승인 뒤 변경: 제보 +1건')).toBeInTheDocument()
  })
})

describe('409 이미 결정됨', () => {
  it('안내를 띄우고 초안을 다시 불러와 승인 기록을 보여 준다', async () => {
    const user = userEvent.setup()
    const { mock } = setup()
    const card = await findCard(TICKET)
    // 다른 탭에서 먼저 승인한 것처럼 화면 캐시 밖에서 승인한다
    const current = await mock.getDraft('DRF-ISS-001-TICKET')
    await mock.decideDraft('DRF-ISS-001-TICKET', {
      action: 'APPROVE',
      editable: {},
      countsVersion: current.countsVersion,
    })
    await user.click(within(card).getByRole('button', { name: '승인' }))
    expect(await within(card).findByText('이미 승인된 초안입니다.')).toBeInTheDocument()
    expect(await within(card).findByRole('group', { name: '티켓 생성됨' })).toBeInTheDocument()
  })

  it('초안은 한 번만 다시 부르고 이슈와 타임라인도 다시 불러오게 한다', async () => {
    const user = userEvent.setup()
    const { mock, getDraftSpy, queryClient } = setup()
    const card = await findCard(TICKET)
    const current = await mock.getDraft('DRF-ISS-001-TICKET')
    await mock.decideDraft('DRF-ISS-001-TICKET', {
      action: 'APPROVE',
      editable: {},
      countsVersion: current.countsVersion,
    })
    const invalidateSpy = vi.spyOn(queryClient, 'invalidateQueries')
    const loadsBefore = getDraftSpy.mock.calls.filter((c) => c[0] === 'DRF-ISS-001-TICKET').length
    await user.click(within(card).getByRole('button', { name: '승인' }))
    await within(card).findByRole('group', { name: '티켓 생성됨' })
    const keys = invalidateSpy.mock.calls.map((c) => c[0]?.queryKey)
    expect(keys).toContainEqual(['issue', ISSUE_ID])
    expect(keys).toContainEqual(['timeline', PACKAGE_ID])
    // 훅의 무효화와 화면의 refetch가 겹쳐 두 번 부르지 않는다
    const loads = getDraftSpy.mock.calls.filter((c) => c[0] === 'DRF-ISS-001-TICKET').length
    expect(loads - loadsBefore).toBe(1)
  })
})

describe('초안이 없을 때', () => {
  it('확인 질문이 없는 이슈는 티켓만 그린다', async () => {
    setup(createMemoryStorage(), 'ISS-003')
    await findCard(TICKET)
    expect(screen.queryByRole('article', { name: QUESTION })).toBeNull()
  })
})

describe('기준 업데이트 추정 출시일 (04-api 0.3, FR-02)', () => {
  it('baseDateEstimated면 티켓 고정 칸의 기준일 옆에 추정 출시일(첫 리뷰 기준)을 붙인다', async () => {
    setup()
    const card = await findCard(TICKET)
    const locked = within(card).getByRole('group', { name: '자동으로 채워지는 칸' })
    expect(within(locked).getByText(/기준일 .*추정 출시일\(첫 리뷰 기준\)/)).toBeInTheDocument()
  })
})

describe('처음으로 되돌리기 뒤 (기능명세서 4.6)', () => {
  const SERVER_TITLE = '[3.1.0] 유료 구역(GLL) 진입 시 오류 후 타이틀 화면으로 돌아감'

  it('승인했던 초안이 승인 대기로 돌아오면 고친 값과 안내가 남지 않는다', async () => {
    const user = userEvent.setup()
    const { mock, queryClient, decideSpy } = setup()
    const card = await findCard(TICKET)

    const title = within(card).getByLabelText('제목')
    await user.clear(title)
    await user.type(title, '고친 제목')
    await user.click(within(card).getByRole('button', { name: '수정 후 승인' }))
    await within(card).findByRole('group', { name: '티켓 생성됨' })

    // 앱의 되돌리기 훅과 같이: 서버에서 지우고 모든 조회를 다시 부른다
    await mock.resetVisitor()
    await queryClient.invalidateQueries()

    await within(card).findByRole('button', { name: '승인' })
    expect(within(card).getByLabelText('제목')).toHaveValue(SERVER_TITLE)
    expect(within(card).queryByRole('button', { name: '수정 후 승인' })).toBeNull()
    expect(within(card).queryByRole('alert')).toBeNull()

    await user.click(within(card).getByRole('button', { name: '승인' }))
    await within(card).findByRole('group', { name: '티켓 생성됨' })
    expect(requestOf(decideSpy, 1).editable).toEqual({})
  })

  it('이미 승인됨 안내도 되돌리기 뒤에는 사라진다', async () => {
    const user = userEvent.setup()
    const { mock, queryClient } = setup()
    const card = await findCard(TICKET)
    const current = await mock.getDraft('DRF-ISS-001-TICKET')
    await mock.decideDraft('DRF-ISS-001-TICKET', {
      action: 'APPROVE',
      editable: {},
      countsVersion: current.countsVersion,
    })
    await user.click(within(card).getByRole('button', { name: '승인' }))
    await within(card).findByRole('group', { name: '티켓 생성됨' })
    expect(within(card).getByText('이미 승인된 초안입니다.')).toBeInTheDocument()

    await mock.resetVisitor()
    await queryClient.invalidateQueries()

    await within(card).findByRole('button', { name: '승인' })
    expect(within(card).queryByText('이미 승인된 초안입니다.')).toBeNull()
  })
})
