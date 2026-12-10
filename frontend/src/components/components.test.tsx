import { fireEvent, render, screen, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/api/client'
import { makeCount, makePost } from '@/lib/testData'
import { CountLines } from './CountLines'
import { ErrorNotice } from './Feedback'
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
