import { describe, expect, it } from 'vitest'
import { changedFields } from './decision'

describe('changedFields', () => {
  it('서버 값과 다른 칸만 남긴다', () => {
    expect(changedFields({ title: 'A', symptom: 'B' }, { title: 'A2', symptom: 'B' })).toEqual({ title: 'A2' })
  })

  it('원본이 null이고 입력이 빈 문자열이면 고치지 않은 것으로 본다', () => {
    expect(changedFields({ reproHints: null }, { reproHints: '' })).toEqual({})
  })

  it('원본이 null이고 입력이 공백뿐이어도 고치지 않은 것으로 본다', () => {
    expect(changedFields({ reproHints: null }, { reproHints: '  \n ' })).toEqual({})
  })

  it('원본이 null이고 글자를 입력하면 고친 것이다', () => {
    expect(changedFields({ reproHints: null }, { reproHints: '단서' })).toEqual({ reproHints: '단서' })
  })

  it('원본이 글자였는데 다 지우면 지금처럼 빈 문자열로 고친 것이다', () => {
    expect(changedFields({ title: '제목' }, { title: '' })).toEqual({ title: '' })
  })
})
