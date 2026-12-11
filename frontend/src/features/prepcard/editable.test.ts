import { describe, expect, it } from 'vitest'
import type { PrepCardItemEditable } from '@/api/types'
import { changedEditable, fieldText, linesToList } from './editable'

const original: PrepCardItemEditable = {
  expectedInquiries: ['가', '나'],
  preCheckRequest: '확인',
  answerTemplateKo: '한',
  answerTemplateJa: '日',
  answerTemplateJaKo: '번역',
  watchItem: '감시',
}

describe('준비 카드 고칠 수 있는 칸', () => {
  it('줄 단위 배열: 빈 줄과 앞뒤 공백을 뺀다', () => {
    expect(linesToList(' 가 \r\n\n나\n  \n')).toEqual(['가', '나'])
  })

  it('예상 문의는 한 줄에 하나씩 글로 보여 준다', () => {
    expect(fieldText(original, 'expectedInquiries')).toBe('가\n나')
    expect(fieldText(original, 'watchItem')).toBe('감시')
  })

  it('달라진 칸만 남긴다', () => {
    expect(changedEditable(original, { expectedInquiries: '가\n\n나\n', watchItem: '감시' })).toEqual({})
    expect(changedEditable(original, { expectedInquiries: '가', preCheckRequest: '고침' })).toEqual({
      expectedInquiries: ['가'],
      preCheckRequest: '고침',
    })
  })
})
