import { describe, expect, it } from 'vitest'
import {
  changeKindLabel, draftKindLabel, draftStatusLabel, basisTypeLabel, holdReasonLabel,
  issueStatusLabel, langLabel, prepCardStatusLabel, severityLabel, typeLabel,
  updateStatusLabel, urgencyLabel, verdictLabel,
} from './labels'
import { makeCount } from './testData'

describe('labels', () => {
  it('verdictLabel', () => {
    expect(verdictLabel(makeCount({ verdict: 'INCREASE' }))).toBe('증가')
    expect(verdictLabel(makeCount({ verdict: 'LOW_SAMPLE' }))).toBe('판단 보류(표본 부족)')
    expect(verdictLabel(makeCount({ verdict: 'OUT_OF_RANGE', outOfRangeReason: 'COLLECTION' }))).toBe('비교 불가(수집 기간 부족)')
    expect(verdictLabel(makeCount({ verdict: 'OUT_OF_RANGE', outOfRangeReason: 'PROCESSING' }))).toBe('비교 불가(처리 범위 밖)')
    expect(verdictLabel(makeCount({ verdict: 'OUT_OF_RANGE', outOfRangeReason: null }))).toBe('비교 불가')
  })
  it('null 문구', () => {
    expect(urgencyLabel(null)).toBe('긴급도 없음')
    expect(typeLabel(null)).toBe('유형 없음')
  })
  it('긴급도와 심각도는 따로다', () => {
    expect(urgencyLabel('HIGH')).toBe('긴급 높음')
    expect(urgencyLabel('NORMAL')).toBe('긴급 보통')
    expect(urgencyLabel('LOW')).toBe('긴급 낮음')
    expect(severityLabel('HIGH')).toBe('심각도 제안: 높음')
    expect(severityLabel('MEDIUM')).toBe('심각도 제안: 중간')
    expect(severityLabel('LOW')).toBe('심각도 제안: 낮음')
    expect(severityLabel('CRITICAL')).toBe('심각도 제안: CRITICAL')
  })
  it('나머지 이름', () => {
    expect(typeLabel('ACCOUNT')).toBe('계정·정지')
    expect(holdReasonLabel('STAGE_UNKNOWN')).toBe('발생 단계 불명')
    expect(updateStatusLabel('WATCHING')).toBe('출시됨(감시 중)')
    expect(issueStatusLabel('TICKET_APPROVED')).toBe('티켓 승인됨')
    expect(draftStatusLabel('CANCELLED')).toBe('취소됨')
    expect(draftKindLabel('QUESTION')).toBe('확인 질문 초안')
    expect(basisTypeLabel('NONE')).toBe('근거 없음: 일반 점검')
    expect(prepCardStatusLabel('IN_PROGRESS')).toBe('진행 중')
    expect(langLabel('ja')).toBe('일본어')
    expect(changeKindLabel('GACHA')).toBe('가챠')
    expect(changeKindLabel('VERSION')).toBe('VERSION')
  })
})
