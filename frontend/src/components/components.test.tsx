import { fireEvent, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/api/client'
import { makeCount, makePost } from '@/lib/testData'
import { CountLines } from './CountLines'
import { ErrorNotice } from './Feedback'
import { ClampedText, Disclosure } from './Disclosure'
import { Modal } from './Modal'
import { PostRow } from './PostRow'
import { Pagination } from './Pagination'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { Button } from './Button'
import { ListRow, RowList } from './ListRow'
import { Page, PAGE_TITLE_ATTR } from './Page'
import { StatRow } from './StatRow'
import { TabPanel, Tabs } from './Tabs'
import { useSearchTab } from './useSearchTab'

describe('CountLines', () => {
  it('마켓마다 다른 줄', () => {
    render(<CountLines counts={[makeCount(), makeCount({ market: 'KR' })]} />)
    const items = screen.getAllByRole('listitem')
    expect(items).toHaveLength(2)
    expect(items[0]).toHaveTextContent('JP 전 0/23')
    expect(items[1]).toHaveTextContent('KR 전 0/23')
  })
  it('비면 기준 업데이트 없음', () => {
    render(<CountLines counts={[]} />)
    expect(screen.getByText('기준 업데이트 없음')).toBeInTheDocument()
  })
})

describe('PostRow', () => {
  it('REVIEW 구성', () => {
    render(<PostRow post={makePost({ appVersion: null, excerptTruncated: true })} />)
    expect(screen.getByText('실제 리뷰(구글 플레이)')).toBeInTheDocument()
    expect(screen.getByText(/JP · ★ 1 · 버전 미상 · 11-20/)).toBeInTheDocument()
    expect(screen.getByText('타이틀로 돌아가요…')).toBeInTheDocument()
    expect(screen.getByText('긴급 높음')).toBeInTheDocument()
    expect(screen.getByText('같은 증상')).toBeInTheDocument()
  })
  it('INQUIRY 구성과 null 문구, 번역', () => {
    render(
      <PostRow
        post={makePost({
          channel: 'INQUIRY', market: null, rating: null, appVersion: null, synthetic: true,
          typeLabel: null, urgency: null, urgencyReason: null, reason: null, excerptKo: '번역문',
        })}
      />,
    )
    expect(screen.getByText('데모용 가상 데이터')).toBeInTheDocument()
    expect(screen.getByText(/일본어 · 11-20/)).toBeInTheDocument()
    expect(screen.getByText('유형 없음')).toBeInTheDocument()
    expect(screen.getByText('긴급도 없음')).toBeInTheDocument()
    expect(screen.getByText(/기계 번역/)).toBeInTheDocument()
  })
  it('운영자가 옮김, 보류 이유, actions', () => {
    render(
      <PostRow
        post={makePost({ moved: true, holdReason: 'SYMPTOM_UNKNOWN' })}
        actions={<button>옮기기</button>}
      />,
    )
    expect(screen.getByText('운영자가 옮김')).toBeInTheDocument()
    expect(screen.queryByText('같은 증상')).toBeNull()
    expect(screen.getByText('보류 이유: 증상 불명')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '옮기기' })).toBeInTheDocument()
  })
})

describe('Modal', () => {
  it('Esc로 닫힌다', () => {
    const onClose = vi.fn()
    render(<Modal title="조항" open onClose={onClose}>내용</Modal>)
    const dialog = screen.getByRole('dialog')
    expect(within(dialog).getByText('내용')).toBeInTheDocument()
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(onClose).toHaveBeenCalled()
  })
  it('닫혀 있으면 그리지 않는다', () => {
    render(<Modal title="조항" open={false} onClose={() => {}}>내용</Modal>)
    expect(screen.queryByRole('dialog')).toBeNull()
  })
  it('바깥을 누르면 닫힌다', () => {
    const onClose = vi.fn()
    render(<Modal title="조항" open onClose={onClose}>내용</Modal>)
    fireEvent.click(screen.getByTestId('modal-backdrop'))
    expect(onClose).toHaveBeenCalled()
  })
  it('제목은 창 안의 h2에 aria-labelledby로 이어진다', () => {
    render(<Modal title="조항" open onClose={() => {}}>내용</Modal>)
    const dialog = screen.getByRole('dialog', { name: '조항' })
    const heading = within(dialog).getByRole('heading', { level: 2, name: '조항' })
    expect(heading.id).not.toBe('')
    expect(dialog).toHaveAttribute('aria-labelledby', heading.id)
    expect(dialog).not.toHaveAttribute('aria-label')
  })

  function FocusHarness() {
    const [open, setOpen] = useState(false)
    return (
      <>
        <button onClick={() => setOpen(true)}>열기</button>
        <Modal title="조항" open={open} onClose={() => setOpen(false)}>
          <button>첫째</button>
          <button>마지막</button>
        </Modal>
      </>
    )
  }

  it('열리면 초점이 창 안으로 가고, Tab·Shift+Tab이 창 안에서 돈다', async () => {
    const user = userEvent.setup()
    render(<FocusHarness />)
    await user.click(screen.getByRole('button', { name: '열기' }))
    const dialog = screen.getByRole('dialog')
    expect(dialog.contains(document.activeElement)).toBe(true)

    const close = within(dialog).getByRole('button', { name: '닫기' })
    const last = within(dialog).getByRole('button', { name: '마지막' })
    last.focus()
    await user.tab()
    expect(document.activeElement).toBe(close)
    await user.tab({ shift: true })
    expect(document.activeElement).toBe(last)
  })

  it('닫히면 열기 전에 초점이 있던 요소로 돌아간다', async () => {
    const user = userEvent.setup()
    render(<FocusHarness />)
    const opener = screen.getByRole('button', { name: '열기' })
    await user.click(opener)
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(document.activeElement).toBe(opener)
  })
})

describe('ErrorNotice', () => {
  it('ApiError 메시지', () => {
    render(<ErrorNotice error={new ApiError(404, 'NOT_FOUND', '없는 이슈입니다')} />)
    expect(screen.getByText('없는 이슈입니다')).toBeInTheDocument()
  })
  it('다시 시도', () => {
    const onRetry = vi.fn()
    render(<ErrorNotice error={new Error('x')} onRetry={onRetry} />)
    expect(screen.getByText('불러오지 못했습니다. 다시 시도해 주세요.')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(onRetry).toHaveBeenCalled()
  })
})

describe('Pagination', () => {
  it('누른 버튼이 끝 쪽에서 꺼지면 반대쪽 버튼으로 초점을 옮긴다', async () => {
    const user = userEvent.setup()
    function Pager() {
      const [page, setPage] = useState(0)
      return <Pagination page={page} size={20} total={30} onPageChange={setPage} />
    }
    render(<Pager />)
    const next = screen.getByRole('button', { name: '다음' })
    const prev = screen.getByRole('button', { name: '이전' })
    await user.click(next)
    expect(next).toBeDisabled()
    expect(prev).toHaveFocus()
    await user.click(prev)
    expect(prev).toBeDisabled()
    expect(next).toHaveFocus()
  })
  it('표시 범위', () => {
    render(<Pagination page={1} size={20} total={45} onPageChange={() => {}} />)
    expect(screen.getByText('21–40 / 전체 45건')).toBeInTheDocument()
  })
})

describe('Disclosure와 ClampedText', () => {
  it('Disclosure는 접힌 내용도 DOM에 두고 누르면 열린다', async () => {
    const user = userEvent.setup()
    render(<Disclosure summary="판단 이유 보기">숨은 글</Disclosure>)
    const details = screen.getByText('숨은 글').closest('details') as HTMLDetailsElement
    expect(details.open).toBe(false)
    await user.click(screen.getByText('판단 이유 보기'))
    expect(details.open).toBe(true)
  })
  it('ClampedText는 jsdom처럼 잴 수 없으면 버튼 없이 글만, 넘치면 버튼으로 펼친다', async () => {
    const user = userEvent.setup()
    const { unmount } = render(<ClampedText text="짧은 글" moreLabel="더 보기" />)
    expect(screen.getByText('짧은 글')).toBeInTheDocument()
    expect(screen.queryByRole('button')).toBeNull()
    unmount()
    const spy = vi.spyOn(HTMLElement.prototype, 'scrollHeight', 'get').mockReturnValue(100)
    vi.spyOn(HTMLElement.prototype, 'clientHeight', 'get').mockReturnValue(40)
    render(<ClampedText text="긴 글" moreLabel="더 보기" />)
    const button = screen.getByRole('button', { name: '더 보기' })
    expect(button).toHaveAttribute('aria-expanded', 'false')
    await user.click(button)
    expect(screen.getByRole('button', { name: '접기' })).toHaveAttribute('aria-expanded', 'true')
    spy.mockRestore()
    vi.restoreAllMocks()
  })
})

describe('Button', () => {
  it('주 버튼은 먹색 면이고 파랑 면을 쓰지 않는다', () => {
    render(<Button variant="primary">승인</Button>)
    const button = screen.getByRole('button', { name: '승인' })
    expect(button.className).toContain('bg-primary')
    expect(button.className).not.toContain('bg-accent')
    expect(button.className).toContain('rounded-md')
  })
})

describe('Page', () => {
  it('뒤로 링크, 초점을 받을 수 있는 h1 제목, 동작 자리, 본문', () => {
    render(
      <MemoryRouter>
        <Page title="이슈 제목" back={{ to: '/apps/a', label: '이슈' }} actions={<button>초안 검토</button>}>
          <p>본문</p>
        </Page>
      </MemoryRouter>,
    )
    const title = screen.getByRole('heading', { level: 1, name: '이슈 제목' })
    expect(title).toHaveAttribute('tabindex', '-1')
    expect(title).toHaveAttribute(PAGE_TITLE_ATTR)
    expect(screen.getByRole('link', { name: '이슈' })).toHaveAttribute('href', '/apps/a')
    expect(screen.getByRole('button', { name: '초안 검토' })).toBeInTheDocument()
    expect(screen.getByText('본문')).toBeInTheDocument()
  })
  it('title이 없으면 제목 줄을 그리지 않는다', () => {
    render(
      <MemoryRouter>
        <Page>
          <p>본문</p>
        </Page>
      </MemoryRouter>,
    )
    expect(screen.queryByRole('heading')).toBeNull()
  })
})

describe('StatRow', () => {
  it('이름과 값을 dt·dd로 그리고 값은 받은 그대로', () => {
    render(
      <StatRow
        label="건수"
        items={[
          { label: '실제 리뷰', value: 12 },
          { label: '가상 문의', value: 2 },
        ]}
      />,
    )
    const list = screen.getByLabelText('건수')
    const terms = within(list).getAllByRole('term')
    const values = within(list).getAllByRole('definition')
    expect(terms.map((t) => t.textContent)).toEqual(['실제 리뷰', '가상 문의'])
    expect(values.map((v) => v.textContent)).toEqual(['12', '2'])
  })
})

describe('ListRow', () => {
  it('to가 있으면 행 전체가 링크이고 current면 aria-current, trailing은 링크 밖', () => {
    render(
      <MemoryRouter>
        <RowList label="목록">
          <ListRow to="/x" title="타이틀 복귀 오류" meta="문의 2건" current trailing={<button>넣기</button>} />
          <ListRow title="링크 없음" />
        </RowList>
      </MemoryRouter>,
    )
    const list = screen.getByRole('list', { name: '목록' })
    expect(within(list).getAllByRole('listitem')).toHaveLength(2)
    const link = screen.getByRole('link', { name: /타이틀 복귀 오류/ })
    expect(link).toHaveAttribute('href', '/x')
    expect(link).toHaveAttribute('aria-current', 'page')
    expect(link).toHaveTextContent('문의 2건')
    expect(link).not.toContainElement(screen.getByRole('button', { name: '넣기' }))
    expect(screen.getAllByRole('link')).toHaveLength(1)
  })
})

describe('Tabs', () => {
  const IDS = ['overview', 'posts', 'drafts'] as const
  const LABELS = { overview: '개요', posts: '묶인 글', drafts: '초안' }

  function SearchTabs() {
    const { current, toFor } = useSearchTab(IDS, 'overview')
    const location = useLocation()
    return (
      <>
        <Tabs
          label="이슈 보기"
          idBase="t"
          value={current}
          withPanels
          items={IDS.map((id) => ({ id, label: LABELS[id], to: toFor(id) }))}
        />
        {IDS.map((id) => (
          <TabPanel key={id} idBase="t" id={id} selected={current === id}>
            {id === 'drafts' ? <input aria-label="초안 입력" /> : `${LABELS[id]} 내용`}
          </TabPanel>
        ))}
        <p data-testid="search">{location.search}</p>
      </>
    )
  }

  function renderTabs(path = '/issue?x=1') {
    return render(
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/issue" element={<SearchTabs />} />
        </Routes>
      </MemoryRouter>,
    )
  }

  it('?tab=이 없으면 기본 탭, 탭 역할과 aria-selected, 패널 연결', () => {
    renderTabs()
    const tablist = screen.getByRole('tablist', { name: '이슈 보기' })
    const tabs = within(tablist).getAllByRole('tab')
    expect(tabs.map((t) => t.textContent)).toEqual(['개요', '묶인 글', '초안'])
    expect(tabs[0]).toHaveAttribute('aria-selected', 'true')
    expect(tabs[1]).toHaveAttribute('aria-selected', 'false')
    expect(tabs[0]).toHaveAttribute('tabindex', '0')
    expect(tabs[1]).toHaveAttribute('tabindex', '-1')
    const panel = screen.getByRole('tabpanel', { name: '개요' })
    expect(tabs[0]).toHaveAttribute('aria-controls', panel.id)
    expect(panel).toHaveTextContent('개요 내용')
  })

  it('누르면 ?tab=이 바뀌고 다른 쿼리는 남는다. 안 고른 패널도 DOM에 남아 입력이 사라지지 않는다', async () => {
    const user = userEvent.setup()
    renderTabs('/issue?x=1&tab=drafts')
    const input = screen.getByRole('textbox', { name: '초안 입력' })
    await user.type(input, '고친 글')
    await user.click(screen.getByRole('tab', { name: '묶인 글' }))
    expect(screen.getByTestId('search')).toHaveTextContent('?x=1&tab=posts')
    expect(screen.getByRole('tab', { name: '묶인 글' })).toHaveAttribute('aria-selected', 'true')
    // 숨긴 패널의 입력은 그대로 있다
    expect(document.getElementById('t-panel-drafts')).not.toBeVisible()
    await user.click(screen.getByRole('tab', { name: '초안' }))
    expect(screen.getByRole('textbox', { name: '초안 입력' })).toHaveValue('고친 글')
  })

  it('좌우 화살표로 옆 탭을 열고 초점을 옮긴다(끝에서 처음으로 돈다)', async () => {
    const user = userEvent.setup()
    renderTabs()
    screen.getByRole('tab', { name: '개요' }).focus()
    await user.keyboard('{ArrowRight}')
    expect(screen.getByRole('tab', { name: '묶인 글' })).toHaveAttribute('aria-selected', 'true')
    expect(document.activeElement).toBe(screen.getByRole('tab', { name: '묶인 글' }))
    await user.keyboard('{ArrowLeft}{ArrowLeft}')
    expect(screen.getByRole('tab', { name: '초안' })).toHaveAttribute('aria-selected', 'true')
    expect(document.activeElement).toBe(screen.getByRole('tab', { name: '초안' }))
  })

  it('모르는 tab 값이면 기본 탭', () => {
    renderTabs('/issue?tab=zzz')
    expect(screen.getByRole('tab', { name: '개요' })).toHaveAttribute('aria-selected', 'true')
  })

  it('경로식 탭: 지금 경로의 탭이 고른 탭이고 aria-controls는 없다', () => {
    render(
      <MemoryRouter initialEntries={['/holds']}>
        <Tabs
          label="보류함 목록"
          idBase="h"
          value="holds"
          items={[
            { id: 'holds', label: '보류', to: '/holds' },
            { id: 'ungrouped', label: '긴급 높음(묶이지 않음)', to: '/ungrouped' },
          ]}
        />
      </MemoryRouter>,
    )
    const tab = screen.getByRole('tab', { name: '긴급 높음(묶이지 않음)' })
    expect(tab).toHaveAttribute('href', '/ungrouped')
    expect(tab).not.toHaveAttribute('aria-controls')
    expect(screen.getByRole('tab', { name: '보류' })).toHaveAttribute('aria-selected', 'true')
  })
})
