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
