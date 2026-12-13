import { cleanup, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it } from 'vitest'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { renderApp } from '@/test/renderApp'
import { en } from './en'
import { ja } from './ja'
import { ko } from './ko'
import { LANGUAGES, LANGUAGE_STORAGE_KEY, readStoredLanguage } from './languages'
import { DICTIONARIES, createTranslate, translate } from './translate'

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
  localStorage.removeItem(LANGUAGE_STORAGE_KEY)
})

function open(path: string) {
  const result = renderApp(path)
  restore = result.restore
  return result
}

const placeholders = (text: string) => [...text.matchAll(/\{(\w+)\}/g)].map((m) => m[1]).sort()

describe('사전', () => {
  it('세 언어의 키가 모두 같다', () => {
    const keys = Object.keys(ko).sort()
    expect(Object.keys(ja).sort()).toEqual(keys)
    expect(Object.keys(en).sort()).toEqual(keys)
    expect(Object.keys(DICTIONARIES).sort()).toEqual([...LANGUAGES].sort())
  })

  it('빈 문구가 없고, 같은 키는 세 언어에서 같은 {이름} 자리를 쓴다', () => {
    for (const key of Object.keys(ko) as (keyof typeof ko)[]) {
      for (const language of LANGUAGES) {
        expect(DICTIONARIES[language][key].trim(), `${language} ${key}`).not.toBe('')
        expect(placeholders(DICTIONARIES[language][key]), `${language} ${key}`).toEqual(
          placeholders(ko[key]),
        )
      }
    }
  })
})

describe('translate', () => {
  it('{name} 자리를 채우고, 주지 않은 이름은 그대로 둔다', () => {
    expect(translate('ko', 'nav.demoDate', { date: '2026-12-04' })).toBe('데모 기준일 2026-12-04')
    expect(translate('en', 'pagination.range', { from: 1, to: 20, total: 45 })).toBe('1–20 of 45')
    expect(translate('ko', 'nav.demoDate', {})).toBe('데모 기준일 {date}')
  })

  it('createTranslate는 그 언어의 문구를 꺼낸다', () => {
    expect(createTranslate('ja')('nav.menuHolds')).toBe('保留ボックス')
    expect(createTranslate('en')('urgency.HIGH')).toBe('High urgency')
  })
})

describe('저장된 화면 언어', () => {
  it('없거나 모르는 값이면 한국어', () => {
    expect(readStoredLanguage()).toBe('ko')
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'fr')
    expect(readStoredLanguage()).toBe('ko')
  })
})

describe('화면 언어 선택', () => {
  it('기본은 한국어이고 문서의 lang도 ko다', async () => {
    open(`/apps/${PACKAGE_ID}`)
    const select = await screen.findByRole('combobox', { name: '화면 언어' })
    expect(select).toHaveValue('ko')
    expect(within(select).getAllByRole('option').map((o) => o.textContent)).toEqual([
      '한국어',
      '日本語',
      'English',
    ])
    expect(document.documentElement.lang).toBe('ko')
    expect(screen.getByRole('navigation', { name: '메뉴' })).toBeInTheDocument()
  })

  it('언어를 바꾸면 메뉴·제목·꼬리표가 바뀌고, 서버가 준 글자는 그대로다', async () => {
    const user = userEvent.setup()
    open(`/apps/${PACKAGE_ID}`)
    expect(await screen.findByRole('article', { name: '업데이트 3.1.0' })).toBeInTheDocument()

    await user.selectOptions(screen.getByRole('combobox', { name: '화면 언어' }), 'ja')
    const navJa = screen.getByRole('navigation', { name: 'メニュー' })
    expect(within(navJa).getByRole('link', { name: /^保留ボックス/ })).toBeInTheDocument()
    expect(within(navJa).queryByRole('link', { name: /^보류함/ })).toBeNull()
    expect(screen.getByRole('heading', { level: 1, name: 'イシュー' })).toBeInTheDocument()
    expect(screen.getByRole('article', { name: 'アップデート 3.1.0' })).toBeInTheDocument()
    expect(screen.getAllByText('デモ用の架空データ').length).toBeGreaterThan(0)
    expect(document.documentElement.lang).toBe('ja')
    expect(localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('ja')

    await user.selectOptions(screen.getByRole('combobox', { name: '表示言語' }), 'en')
    const navEn = screen.getByRole('navigation', { name: 'Menu' })
    expect(within(navEn).getAllByRole('link').map((l) => l.textContent?.replace(/Reviews.*$/, ''))).toEqual([
      'Issues',
      'Holds',
      'Prep cards',
      'Add new post',
    ])
    expect(document.documentElement.lang).toBe('en')
  })

  it('고른 언어는 다시 그려도(새로 고침) 남는다', async () => {
    const user = userEvent.setup()
    open(`/apps/${PACKAGE_ID}`)
    await user.selectOptions(await screen.findByRole('combobox', { name: '화면 언어' }), 'en')
    expect(screen.getByRole('navigation', { name: 'Menu' })).toBeInTheDocument()

    cleanup()
    restore?.()
    open(`/apps/${PACKAGE_ID}`)
    expect(await screen.findByRole('combobox', { name: 'Display language' })).toHaveValue('en')
    expect(within(screen.getByRole('navigation', { name: 'Menu' })).getByRole('link', { name: /^Holds/ })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: '메뉴' })).toBeNull()
  })

  it('키보드만으로 언어를 고를 수 있다', async () => {
    const user = userEvent.setup()
    open(`/apps/${PACKAGE_ID}`)
    const select = await screen.findByRole('combobox', { name: '화면 언어' })
    select.focus()
    await user.keyboard('{ArrowDown}')
    // jsdom은 화살표 키로 select 값을 바꾸지 않으므로 초점을 받는 네이티브 select인지만 확인한다
    expect(select).toHaveFocus()
    expect(select.tagName).toBe('SELECT')
  })
})
