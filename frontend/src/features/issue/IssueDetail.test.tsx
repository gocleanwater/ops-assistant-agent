import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ApiClient } from '@/api/client'
import type { IssueDetail as IssueDetailData } from '@/api/types'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { renderApp } from '@/test/renderApp'

// 초안 탭의 내용(초안 카드)은 DraftsPanel.test와 IssueRoute.test가 검사한다. 여기서는 막아 둔다.
vi.mock('@/features/drafts/DraftsPanel', () => ({
  DraftsPanel: () => <div>초안 패널(가짜)</div>,
}))

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
})

function open(
  issueId = 'ISS-001',
  override?: (api: ApiClient) => ApiClient,
  search = '',
) {
  const result = renderApp(`/apps/${PACKAGE_ID}/issues/${issueId}${search}`, override)
  restore = result.restore
  return result
}

async function detail() {
  return within(await screen.findByRole('region', { name: '이슈 상세' }))
}

/** 탭을 눌러 연다(이름은 개요 / 묶인 글 / 다음 할 일 / 초안) */
async function openTab(name: string) {
  fireEvent.click(await screen.findByRole('tab', { name }))
  await waitFor(() => expect(screen.getByRole('tab', { name })).toHaveAttribute('aria-selected', 'true'))
}

describe('이슈 상세 (SC-3)', () => {
  it('① JP 전후 한 줄, KR은 다른 요소로 판단 보류, 기간 겹침', async () => {
    open()
    const view = await detail()
    const impact = (await view.findByRole('heading', { name: '업데이트 영향' })).closest('section') as HTMLElement
    const [jp, kr] = within(within(impact).getAllByRole('list')[0]).getAllByRole('listitem')
    expect(jp).toHaveTextContent('JP 전 0/23 → 후 10/28 (버전 미상 1건) · 증가')
    expect(kr).not.toBe(jp)
    expect(kr).toHaveTextContent('판단 보류(표본 부족)')
    expect(view.getByText('기간 겹침: 3.0.0(11-04), 3.1.1(11-23), 3.2.0(11-26)')).toBeInTheDocument()
  })

  it('② 관련 가능성 항목은 가능성이라는 말과 가상 데이터 배지와 함께', async () => {
    open()
    const view = await detail()
    const item = await view.findByText('관련 가능성: GLL 무료 체험 이벤트 시작')
    const row = item.parentElement as HTMLElement
    expect(within(row).getByText('데모용 가상 데이터')).toBeInTheDocument()
    expect(view.getByText(/가능성이 있습니다/)).toBeInTheDocument()
  })

  it('③ 빠진 정보 숫자 버튼을 누르면 묶인 글 탭이 열려 그 글만 보이고 전체 보기로 돌아온다', async () => {
    open('ISS-001', undefined, '?tab=actions')
    const view = await detail()
    const row = (await view.findByText(/기기 정보이\(가\) 필요한 제보 14건 중/)).closest('li') as HTMLElement
    expect(row).toHaveTextContent('기기 정보이(가) 필요한 제보 14건 중 12건 미확인')
    await waitFor(() => expect(view.getByText('묶인 글 14건')).toBeInTheDocument())
    fireEvent.click(within(row).getByRole('button', { name: /기기 정보 미확인 글 12건/ }))
    await waitFor(() => expect(screen.getByRole('tab', { name: '묶인 글' })).toHaveAttribute('aria-selected', 'true'))
    // 누른 버튼은 숨겨지므로 초점이 묶인 글 패널로 간다
    await waitFor(() => expect(screen.getByRole('tabpanel', { name: '묶인 글' })).toHaveFocus())
    expect(await view.findByRole('heading', { name: '묶인 글 12건' })).toBeInTheDocument()
    expect(view.getByText("'기기 정보' 미확인 글만 보는 중")).toBeInTheDocument()
    fireEvent.click(view.getByRole('button', { name: '전체 보기' }))
    expect(await view.findByText('묶인 글 14건')).toBeInTheDocument()
    expect(view.queryByText(/미확인 글만 보는 중/)).not.toBeInTheDocument()
  })

  it('④ 다음 할 일의 조항 번호 버튼을 누르면 조항 원문 창', async () => {
    open('ISS-001', undefined, '?tab=actions')
    const view = await detail()
    const actions = (await view.findByRole('heading', { name: '다음 할 일' })).closest('section') as HTMLElement
    fireEvent.click(within(actions).getByRole('button', { name: '조항 M-05 원문 보기' }))
    const dialog = await screen.findByRole('dialog')
    expect(await within(dialog).findByText('M-05')).toBeInTheDocument()
    expect(within(dialog).getByText('데모용 가상 데이터')).toBeInTheDocument()
  })
})

describe('이슈 상세 그 밖', () => {
  it('채널별 건수, 묶인 글 total, 긴급도, 열림 상태', async () => {
    open()
    const view = await detail()
    expect(await view.findByText('실제 리뷰 12건 · 가상 문의 2건')).toBeInTheDocument()
    expect(await view.findByText('묶인 글 14건')).toBeInTheDocument()
    // 제목은 화면 제목(h1), 그 아래 꼬리표 줄
    expect(view.getByRole('heading', { level: 1, name: '타이틀 복귀 오류' })).toBeInTheDocument()
    const tags = view.getByRole('group', { name: '이슈 속성' })
    expect(within(tags).getByText('긴급 높음')).toBeInTheDocument()
    expect(within(tags).getByText('열림')).toBeInTheDocument()
    expect(view.getByText(/^기준 업데이트: 3\.1\.0/)).toBeInTheDocument()
  })

  it('개요의 숫자 칸 줄은 서버가 준 묶인 글 total과 채널별 건수 그대로', async () => {
    open()
    const view = await detail()
    const row = await view.findByLabelText('건수 요약')
    await waitFor(() => expect(within(row).getByText('14')).toBeInTheDocument())
    const cells = within(row).getAllByRole('definition').map((d) => d.textContent)
    expect(cells).toEqual(['14', '12', '2'])
    const terms = within(row).getAllByRole('term').map((d) => d.textContent)
    expect(terms).toEqual(['묶인 글', '실제 리뷰', '가상 문의'])
  })

  it('담당이 null인 칸은 확인된 정보 없음', async () => {
    open('ISS-001', undefined, '?tab=actions')
    const view = await detail()
    const actions = (await view.findByRole('heading', { name: '다음 할 일' })).closest('section') as HTMLElement
    const third = within(actions).getAllByRole('listitem')[2]
    expect(third).toHaveTextContent('담당: 확인된 정보 없음')
    expect(third).toHaveTextContent('완료 여부: 확인된 정보 없음')
  })

  it('초안 탭에 초안 패널을 그린다', async () => {
    open()
    await openTab('초안')
    const panel = within(screen.getByRole('tabpanel', { name: '초안' }))
    expect(await panel.findByText('초안 패널(가짜)')).toBeVisible()
    expect(panel.getByRole('region', { name: '초안과 승인' })).toBeInTheDocument()
  })

  it('없는 이슈 id는 안내', async () => {
    open('ISS-999')
    const view = await detail()
    expect(await view.findByText('이 이슈를 찾을 수 없습니다.')).toBeInTheDocument()
  })

  it('한 번 불러온 뒤 다시 불러오기가 실패해도 내용은 남고 안내가 함께 보인다', async () => {
    let fail = false
    const { queryClient } = open('ISS-001', (api) => ({
      ...api,
      getIssue: (id, ...rest) => (fail ? Promise.reject(new Error('x')) : api.getIssue(id, ...rest)),
    }))
    const view = await detail()
    await view.findByRole('heading', { name: '업데이트 영향' })
    fail = true
    await queryClient.refetchQueries()
    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('불러오지 못했습니다. 다시 시도해 주세요.')
    expect(view.getByRole('heading', { name: '업데이트 영향' })).toBeInTheDocument()
    fail = false
    fireEvent.click(within(alert).getByRole('button', { name: '다시 시도' }))
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
  })
})

/** getIssue 응답만 바꿔 끼운다(나머지는 가짜 서버 그대로) */
function withIssue(patch: (issue: IssueDetailData) => IssueDetailData) {
  return (api: ApiClient): ApiClient => ({
    ...api,
    getIssue: async (id, ...rest) => patch(await api.getIssue(id, ...rest)),
  })
}

async function section(view: ReturnType<typeof within>, name: string) {
  return within((await view.findByRole('heading', { name })).closest('section') as HTMLElement)
}

const STALE = '정정 전 기준 · 다시 계산하지 않음'
const NO_INTERPRETATION = '해석 없음(정정으로 만든 이슈)'

describe('이슈 상세 정정 표시', () => {
  it('stale인 이슈는 요약·업데이트 영향·빠진 정보·다음 할 일 칸마다 표시가 붙고 건수 칸에는 붙지 않는다', async () => {
    open(
      'ISS-001',
      withIssue((i) => ({ ...i, summaryStale: true, manualStale: true, impact: { ...i.impact, stale: true } })),
    )
    const view = await detail()
    for (const name of ['요약', '업데이트 영향']) {
      expect(await (await section(view, name)).findByText(STALE)).toBeInTheDocument()
    }
    expect((await section(view, '건수')).queryByText(STALE)).not.toBeInTheDocument()
    await openTab('다음 할 일')
    for (const name of ['빠진 정보', '다음 할 일']) {
      expect(await (await section(view, name)).findByText(STALE)).toBeInTheDocument()
    }
  })

  it('stale이 아니면 표시가 없다', async () => {
    open()
    const view = await detail()
    await view.findByRole('heading', { name: '요약' })
    expect(view.queryByText(STALE)).not.toBeInTheDocument()
  })
})

describe('이슈 상세 해석 없음 문구', () => {
  it('방문자가 만든 이슈는 요약·업데이트 영향·다음 할 일 칸에 해석 없음이 나온다', async () => {
    open(
      'ISS-001',
      withIssue((i) => ({
        ...i,
        origin: 'VISITOR',
        summary: null,
        actions: [],
        impact: { ...i.impact, relatedChangeItem: null },
      })),
    )
    const view = await detail()
    for (const name of ['요약', '업데이트 영향']) {
      expect(await (await section(view, name)).findByText(NO_INTERPRETATION)).toBeInTheDocument()
    }
    await openTab('다음 할 일')
    expect(await (await section(view, '다음 할 일')).findByText(NO_INTERPRETATION)).toBeInTheDocument()
  })

  it('고정 이슈는 요약이 null이고 다음 할 일이 0건이어도 해석 없음을 붙이지 않고 중립 문구를 쓴다', async () => {
    open(
      'ISS-001',
      withIssue((i) => ({ ...i, origin: 'FIXED', summary: null, actions: [] })),
    )
    const view = await detail()
    expect(await (await section(view, '요약')).findByText('요약 없음')).toBeInTheDocument()
    await openTab('다음 할 일')
    expect(await (await section(view, '다음 할 일')).findByText('다음 할 일 없음')).toBeInTheDocument()
    expect(view.queryByText(NO_INTERPRETATION)).not.toBeInTheDocument()
  })
})

describe('이슈 상세 글의 소속 이유', () => {
  it('운영자가 옮긴 글은 소속 이유 자리에 "운영자가 옮김"이 보인다', async () => {
    open('ISS-001', (api) => ({
      ...api,
      getIssuePosts: async (id, query) => {
        const page = await api.getIssuePosts(id, query)
        return { ...page, items: page.items.map((p, n) => (n === 0 ? { ...p, moved: true } : p)) }
      },
    }))
    const view = await detail()
    await openTab('묶인 글')
    expect(await view.findByText('운영자가 옮김')).toBeVisible()
  })
})
