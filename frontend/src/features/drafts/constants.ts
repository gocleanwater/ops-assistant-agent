// 이슈 상세 초안 탭(초안과 승인)의 문구 만들기와 상수. 문구 자체는 사전(@/i18n)에 있다.
// 근거: 02-functional-spec 4.2·4.4·5.5, 04-api 1.4
// 공통 이름(상태, 종류, 심각도 등)은 '@/lib/labels'를 쓴다.

import type { MessageKey, Translate } from '@/i18n'
import { SEVERITY_KEYS } from '@/lib/labels'

/** 티켓 초안의 칸 이름 (FR-30 아홉 칸 + 심각도 근거)의 사전 키 */
export const TICKET_FIELD_LABEL_KEYS = {
  title: 'draft.ticketField.title',
  symptom: 'draft.ticketField.symptom',
  reproHints: 'draft.ticketField.reproHints',
  affectedVersions: 'draft.ticketField.affectedVersions',
  beforeAfter: 'draft.ticketField.beforeAfter',
  representativePosts: 'draft.ticketField.representativePosts',
  relatedChangeItem: 'draft.ticketField.relatedChangeItem',
  severity: 'draft.ticketField.severity',
  severityReason: 'draft.ticketField.severityReason',
  clauses: 'draft.ticketField.clauses',
} as const satisfies Record<string, MessageKey>

/** 확인 질문 초안의 칸 이름의 사전 키 */
export const QUESTION_FIELD_LABEL_KEYS = {
  body: 'draft.questionField.body',
  missingSummary: 'draft.questionField.missingSummary',
  clauses: 'draft.questionField.clauses',
} as const satisfies Record<string, MessageKey>

/** 티켓에서 고칠 수 있는 칸의 순서 (기록 본문을 보여 줄 때도 이 순서) */
export const TICKET_EDITABLE_KEYS = [
  'title',
  'symptom',
  'reproHints',
  'severity',
  'severityReason',
] as const

export const QUESTION_EDITABLE_KEYS = ['body'] as const

/** 심각도 제안 선택지. 긴급도(긴급 높음/보통/낮음)와는 다른 값이다. */
export const SEVERITY_OPTIONS: readonly { value: string; labelKey: MessageKey }[] = [
  { value: 'HIGH', labelKey: SEVERITY_KEYS.HIGH },
  { value: 'MEDIUM', labelKey: SEVERITY_KEYS.MEDIUM },
  { value: 'LOW', labelKey: SEVERITY_KEYS.LOW },
]

/* 반려 입력 */
export const OTHER_REJECT_CODE = 'OTHER'

/* 결정 실패 안내 */
export const COUNTS_CHANGED_CODE = 'COUNTS_CHANGED'
export const ALREADY_DECIDED_CODE = 'ALREADY_DECIDED'

/* 고정 칸 문구 */
export function affectedVersionLine(t: Translate, version: string, count: number): string {
  return t('draft.affectedVersionLine', { version, count })
}

export function missingSummaryLine(
  t: Translate,
  label: string,
  required: number,
  missing: number,
): string {
  return t('draft.missingSummaryLine', { label, required, missing })
}

export function inquiryChangeLine(t: Translate, atDecision: number, now: number): string {
  return t('draft.inquiryChangeLine', { atDecision, now })
}

/** 음수는 유니코드 빼기 기호(−)로 적는다 */
export function postChangeLine(t: Translate, diff: number): string {
  const sign = diff > 0 ? '+' : '−'
  return t('draft.postChangeLine', { diff: `${sign}${Math.abs(diff)}` })
}
