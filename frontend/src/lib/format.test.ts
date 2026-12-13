import { describe, expect, it } from 'vitest'
import { formatCountLine, formatDateTime, formatShortDate } from './format'
import { createTranslate } from '@/i18n'
import { makeCount } from './testData'

// 화면의 기본 언어(한국어)로 확인한다
const t = createTranslate('ko')

describe('format', () => {
  it('formatShortDate', () => {
    expect(formatShortDate('2026-11-17')).toBe('11-17')
  })
  it('formatDateTime', () => {
    expect(formatDateTime(new Date(2026, 11, 4, 9, 5).toISOString())).toBe('2026-12-04 09:05')
  })
  it('기본 형식', () => {
    expect(formatCountLine(t, makeCount())).toBe('JP 전 0/23 → 후 10/28 · 증가')
  })
  it('버전 미상 표시', () => {
    expect(formatCountLine(t, makeCount(), { showVersionUnknown: true })).toBe(
      'JP 전 0/23 → 후 10/28 (버전 미상 1건) · 증가',
    )
  })
  it('LOW_SAMPLE도 숫자는 그대로', () => {
    expect(formatCountLine(t, makeCount({ verdict: 'LOW_SAMPLE' }))).toBe(
      'JP 전 0/23 → 후 10/28 · 판단 보류(표본 부족)',
    )
  })
})
