// 준비 카드 화면과 근거 이슈 화면에서만 쓰는 문구 만들기와 상수. 문구 자체는 사전(@/i18n)에 있다.
// 근거: 02-functional-spec 2.5·3.6·5.4·5.5, 04-api 1.5, 01-requirements SC-5.
// 공통 이름(근거 표시, 카드 상태, 종류, 가상 배지)은 '@/lib/labels'를 쓴다.

import type { PrepCardItemEditable } from '@/api/types'
import type { MessageKey, Translate } from '@/i18n'

/** 고른 항목을 담는 주소 쿼리 이름 (예: ?item=PCI-001) */
export const ITEM_PARAM = 'item'
/** 근거 이슈 화면이 돌아갈 준비 카드의 업데이트 ID를 담는 주소 쿼리 이름 */
export const FROM_PARAM = 'from'

/* 카드 머리 */
export function basisAtText(t: Translate, formatted: string): string {
  return t('prep.basisAt', { time: formatted })
}
/** 고친 글이 남은 항목이 있으면 "모두 승인"을 막는다(보지 않은 원래 글이 승인되지 않게) */
export function approveAllBlockedText(t: Translate, titles: readonly string[]): string {
  return t('prep.approveAllBlocked', { titles: titles.join(', ') })
}

/* 항목 덩어리 */
export function linkedChangeText(t: Translate, updateLabel: string, title: string): string {
  return t('prep.linkedChange', { update: updateLabel, title })
}

export function inquiryText(t: Translate, n: number): string {
  return t('prep.inquiry', { n })
}

export function inquiryCompareText(t: Translate, basis: number, current: number): string {
  return t('prep.inquiryCompare', { basis, current })
}

/** 후 기간만 다를 때: "JP 근거 기준 10/28 · 정정 뒤 현재 9/28" (04-api 1.5 예) */
export function countCompareText(
  t: Translate,
  market: string,
  basis: { related: number; total: number },
  current: { related: number; total: number },
): string {
  return t('prep.countCompare', {
    market,
    basis: `${basis.related}/${basis.total}`,
    current: `${current.related}/${current.total}`,
  })
}

/** 전 기간이나 판정까지 다를 때: 마켓 뒤 전후 건수·판정을 근거 기준과 현재로 나란히 보여 준다 */
export function countFullCompareText(
  t: Translate,
  market: string,
  basisLine: string,
  currentLine: string,
): string {
  return t('prep.countCompare', { market, basis: basisLine, current: currentLine })
}

/* 결정 패널: 칸 이름의 사전 키 */
export const FIELD_LABEL_KEYS: Record<keyof PrepCardItemEditable, MessageKey> = {
  expectedInquiries: 'prep.field.expectedInquiries',
  preCheckRequest: 'prep.field.preCheckRequest',
  answerTemplateKo: 'prep.field.answerTemplateKo',
  answerTemplateJa: 'prep.field.answerTemplateJa',
  answerTemplateJaKo: 'prep.field.answerTemplateJaKo',
  watchItem: 'prep.field.watchItem',
}

/** 기록된 본문의 칸 이름. 예상 문의는 목록으로 보여 주므로 입력 안내를 뺀다 */
export const RECORD_FIELD_LABEL_KEYS: Record<keyof PrepCardItemEditable, MessageKey> = {
  ...FIELD_LABEL_KEYS,
  expectedInquiries: 'prep.sectionExpected',
}

/** 입력란과 기록된 본문을 보여 주는 순서 */
export const EDITABLE_KEYS: readonly (keyof PrepCardItemEditable)[] = [
  'expectedInquiries',
  'preCheckRequest',
  'answerTemplateKo',
  'answerTemplateJa',
  'answerTemplateJaKo',
  'watchItem',
]

export const ALREADY_DECIDED_CODE = 'ALREADY_DECIDED'
export const NOT_REGISTERED_CODE = 'NOT_REGISTERED'
