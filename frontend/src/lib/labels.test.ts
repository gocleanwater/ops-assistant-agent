import { describe, expect, it } from 'vitest'
import {
  changeKindLabel, draftKindLabel, draftStatusLabel, basisTypeLabel, holdReasonLabel,
  issueStatusLabel, langLabel, prepCardStatusLabel, severityLabel, typeLabel,
  updateStatusLabel, urgencyLabel, verdictLabel,
} from './labels'
import { createTranslate } from '@/i18n'
import { makeCount } from './testData'

// 화면의 기본 언어(한국어)로 확인한다
const t = createTranslate('ko')

describe('labels', () => {
  it('verdictLabel', () => {
    expect(verdictLabel(t, makeCount({ verdict: 'INCREASE' }))).toBe('증가')
    expect(verdictLabel(t, makeCount({ verdict: 'LOW_SAMPLE' }))).toBe('판단 보류(표본 부족)')
    expect(verdictLabel(t, makeCount({ verdict: 'OUT_OF_RANGE', outOfRangeReason: 'COLLECTION' }))).toBe('비교 불가(수집 기간 부족)')
    expect(verdictLabel(t, makeCount({ verdict: 'OUT_OF_RANGE', outOfRangeReason: 'PROCESSING' }))).toBe('비교 불가(처리 범위 밖)')
    expect(verdictLabel(t, makeCount({ verdict: 'OUT_OF_RANGE', outOfRangeReason: null }))).toBe('비교 불가')
  })
  it('null 문구', () => {
    expect(urgencyLabel(t, null)).toBe('긴급도 없음')
    expect(typeLabel(t, null)).toBe('유형 없음')
  })
  it('긴급도와 심각도는 따로다', () => {
    expect(urgencyLabel(t, 'HIGH')).toBe('긴급 높음')
    expect(urgencyLabel(t, 'NORMAL')).toBe('긴급 보통')
    expect(urgencyLabel(t, 'LOW')).toBe('긴급 낮음')
    expect(severityLabel(t, 'HIGH')).toBe('심각도 제안: 높음')
    expect(severityLabel(t, 'MEDIUM')).toBe('심각도 제안: 중간')
    expect(severityLabel(t, 'LOW')).toBe('심각도 제안: 낮음')
    expect(severityLabel(t, 'CRITICAL')).toBe('심각도 제안: CRITICAL')
  })
  it('나머지 이름', () => {
    expect(typeLabel(t, 'ACCOUNT')).toBe('계정·정지')
    expect(holdReasonLabel(t, 'STAGE_UNKNOWN')).toBe('발생 단계 불명')
    expect(holdReasonLabel(t, 'NEW_ISSUE_CANDIDATE')).toBe('새 이슈 후보')
    expect(updateStatusLabel(t, 'WATCHING')).toBe('출시됨(감시 중)')
    expect(issueStatusLabel(t, 'TICKET_APPROVED')).toBe('티켓 승인됨')
    expect(draftStatusLabel(t, 'CANCELLED')).toBe('취소됨')
    expect(draftKindLabel(t, 'QUESTION')).toBe('확인 질문 초안')
    expect(basisTypeLabel(t, 'NONE')).toBe('근거 없음: 일반 점검')
    expect(prepCardStatusLabel(t, 'IN_PROGRESS')).toBe('진행 중')
    expect(langLabel(t, 'ja')).toBe('일본어')
    expect(changeKindLabel(t, 'GACHA')).toBe('가챠')
    expect(changeKindLabel(t, 'VERSION')).toBe('VERSION')
  })
})
