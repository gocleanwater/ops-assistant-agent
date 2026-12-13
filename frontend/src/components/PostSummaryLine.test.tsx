import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { ReactNode } from 'react'
import { afterEach, describe, expect, it } from 'vitest'
import { PACKAGE_ID, POSTS } from '@/api/mock/fixtures'
import type { PostSummary } from '@/api/types'
import { LANGUAGE_STORAGE_KEY, LanguageProvider, type Language } from '@/i18n'
import { makePost } from '@/lib/testData'
import { renderApp } from '@/test/renderApp'
import { PostRow } from './PostRow'

const SUMMARY: PostSummary = {
  ko: '유료 구역에 들어가면 타이틀로 돌아간다는 글입니다.',
  ja: '有料エリアに入るとタイトルに戻されるという内容です。',
  en: 'Says that entering the paid area sends the user back to the title screen.',
}

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
  localStorage.removeItem(LANGUAGE_STORAGE_KEY)
})

/** 저장된 화면 언어로 그린다(언어 선택을 거치지 않고 부품만 볼 때) */
function renderIn(language: Language, node: ReactNode) {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, language)
  return render(<LanguageProvider>{node}</LanguageProvider>)
}

describe('글 요약 (PostRow)', () => {
  it('화면 언어와 글의 언어가 같으면 "요약"과 그 언어의 요약을 보인다', () => {
    render(<PostRow post={makePost({ lang: 'ko', summary: SUMMARY })} />)
    const text = screen.getByTestId('post-summary')
    expect(text).toHaveTextContent(SUMMARY.ko)
    expect(text).toHaveAttribute('lang', 'ko')
    expect(within(text.parentElement!).getByText('요약')).toBeInTheDocument()
    expect(screen.queryByText('요약 · 기계 번역')).toBeNull()
  })

  it('화면 언어와 글의 언어가 다르면 "요약 · 기계 번역"이라고 밝힌다', () => {
    render(<PostRow post={makePost({ lang: 'ja', summary: SUMMARY })} />)
    const text = screen.getByTestId('post-summary')
    expect(text).toHaveTextContent(SUMMARY.ko)
    expect(text).toHaveAttribute('lang', 'ko')
    expect(within(text.parentElement!).getByText('요약 · 기계 번역')).toBeInTheDocument()
  })

  it('일본어 화면: 일본어 글은 "要約", 한국어 글은 "要約 · 機械翻訳"', () => {
    renderIn('ja', <PostRow post={makePost({ lang: 'ja', summary: SUMMARY })} />)
    let text = screen.getByTestId('post-summary')
    expect(text).toHaveTextContent(SUMMARY.ja)
    expect(text).toHaveAttribute('lang', 'ja')
    expect(within(text.parentElement!).getByText('要約')).toBeInTheDocument()

    cleanup()
    renderIn('ja', <PostRow post={makePost({ lang: 'ko', summary: SUMMARY })} />)
    text = screen.getByTestId('post-summary')
    expect(text).toHaveTextContent(SUMMARY.ja)
    expect(within(text.parentElement!).getByText('要約 · 機械翻訳')).toBeInTheDocument()
  })

  it('영어 화면: 어느 글이든 영어 요약과 "Summary · machine translation"', () => {
    renderIn('en', <PostRow post={makePost({ lang: 'ja', summary: SUMMARY })} />)
    const text = screen.getByTestId('post-summary')
    expect(text).toHaveTextContent(SUMMARY.en)
    expect(text).toHaveAttribute('lang', 'en')
    expect(within(text.parentElement!).getByText('Summary · machine translation')).toBeInTheDocument()
  })

  it('요약이 없으면(null) 아무것도 더 그리지 않고, 한국어 번역(excerptKo)은 예전처럼 보인다', () => {
    render(<PostRow post={makePost({ summary: null, excerptKo: '번역문' })} />)
    expect(screen.queryByTestId('post-summary')).toBeNull()
    expect(screen.queryByText('요약')).toBeNull()
    expect(screen.queryByText(/요약 · 기계 번역/)).toBeNull()
    expect(screen.getByText('번역문')).toBeInTheDocument()
    expect(screen.getByText('(기계 번역)')).toBeInTheDocument()
  })

  it('원문 발췌는 요약이 있어도 그대로 보인다', () => {
    render(<PostRow post={makePost({ lang: 'ja', summary: SUMMARY })} />)
    expect(screen.getByText('타이틀로 돌아가요')).toHaveAttribute('lang', 'ja')
  })
})

describe('글 요약 (가짜 응답과 화면)', () => {
  it('가짜 글 대부분에 세 언어 요약이 있고, 요약이 없는 글도 남아 있다', () => {
    const withSummary = POSTS.filter((post) => post.summary !== null)
    expect(withSummary.length).toBeGreaterThan(POSTS.length / 2)
    expect(POSTS.some((post) => post.summary === null)).toBe(true)
    for (const post of withSummary) {
      expect(Object.keys(post.summary!).sort(), post.id).toEqual(['en', 'ja', 'ko'])
      for (const text of Object.values(post.summary!)) expect(text.trim(), post.id).not.toBe('')
    }
  })

  it('이슈의 묶인 글: 화면 언어를 바꾸면 요약과 이름표가 그 언어로 바뀐다', async () => {
    const user = userEvent.setup()
    const result = renderApp(`/apps/${PACKAGE_ID}/issues/ISS-001?tab=posts`)
    restore = result.restore
    // ISS-001의 글은 일본어 리뷰와 일본어·한국어 문의가 섞여 있다
    expect((await screen.findAllByTestId('post-summary'))[0]).toHaveTextContent(/타이틀 화면으로 돌아간다는 글입니다/)
    expect(screen.getAllByText('요약 · 기계 번역').length).toBeGreaterThan(0)

    await user.selectOptions(screen.getByRole('combobox', { name: '화면 언어' }), 'ja')
    const summaries = screen.getAllByTestId('post-summary')
    expect(summaries[0]).toHaveTextContent(/タイトル画面に戻されるという内容です/)
    expect(summaries[0]).toHaveAttribute('lang', 'ja')
    expect(screen.getAllByText('要約').length).toBeGreaterThan(0)
    expect(screen.queryByText('요약 · 기계 번역')).toBeNull()
  })

  it('보류함: 요약이 없는 글에는 요약 줄이 없다', async () => {
    const result = renderApp(`/apps/${PACKAGE_ID}/holds`)
    restore = result.restore
    await screen.findAllByTestId('post-summary')
    // R-00471은 처리에 실패해 요약이 없는 글이다
    const failed = screen.getByText('업데이트하고 나서 뭔가 이상해요. 확인 부탁드립니다.')
    expect(within(failed.parentElement!).queryByTestId('post-summary')).toBeNull()
  })

  it('새 글 넣기: 재생이 끝나면 결과에 그 글의 요약을 보인다', async () => {
    const user = userEvent.setup()
    const result = renderApp(`/apps/${PACKAGE_ID}/replay`, undefined, { mockOptions: { stepGapMs: 0 } })
    restore = result.restore
    const pending = await screen.findByRole('region', { name: '새 글 넣기' })
    const row = (await within(pending).findAllByRole('listitem')).find((li) =>
      /GLL 들어가면 튕겨요/.test(li.textContent ?? ''),
    )
    await user.click(within(row!).getByRole('button'))
    const outcome = await screen.findByRole('group', { name: '재생 결과' })
    // Q-021은 한국어 문의라 한국어 화면에서는 "요약"이다
    expect(within(outcome).getByTestId('post-summary')).toHaveTextContent(/타이틀 화면으로 돌아간다는 글입니다/)
    expect(within(outcome).getByText('요약')).toBeInTheDocument()
  })
})
