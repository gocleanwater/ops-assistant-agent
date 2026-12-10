import { describe, expect, it } from 'vitest'
import { formatCountLine, formatDateTime, formatShortDate } from './format'
import { makeCount } from './testData'

describe('format', () => {
  it('formatShortDate', () => {
    expect(formatShortDate('2026-11-17')).toBe('11-17')
  })
  it('formatDateTime', () => {
    expect(formatDateTime(new Date(2026, 11, 4, 9, 5).toISOString())).toBe('2026-12-04 09:05')
  })
  it('기본 형식', () => {
    expect(formatCountLine(makeCount())).toBe('JP 전 0/23 → 후 10/28 · 증가')
  })
  it('버전 미상 표시', () => {
    expect(formatCountLine(makeCount(), { showVersionUnknown: true })).toBe(
      'JP 전 0/23 → 후 10/28 (버전 미상 1건) · 증가',
    )
  })
  it('LOW_SAMPLE도 숫자는 그대로', () => {
    expect(formatCountLine(makeCount({ verdict: 'LOW_SAMPLE' }))).toBe(
      'JP 전 0/23 → 후 10/28 · 판단 보류(표본 부족)',
    )
  })
})
