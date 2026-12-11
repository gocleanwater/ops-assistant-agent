// 준비 카드 화면과 근거 이슈 화면에서만 쓰는 문구와 상수.
// 근거: 02-functional-spec 2.5·3.6·5.4·5.5, 04-api 1.5, 01-requirements SC-5.
// 공통 이름(근거 표시, 카드 상태, 종류, 가상 배지)은 '@/lib/labels'를 쓴다.

import type { PrepCardItemEditable } from '@/api/types'

/* 화면 단 이름 */
export const PREP_CARD_PANE = '준비 카드'
export const PREP_ITEM_PANE = '사전 확인 요청과 답변 템플릿'
export const BASIS_ISSUE_PANE = '근거 이슈'
export const BASIS_DRAFTS_PANE = '초안과 승인'

/** 고른 항목을 담는 주소 쿼리 이름 (예: ?item=PCI-001) */
export const ITEM_PARAM = 'item'
/** 근거 이슈 화면이 돌아갈 준비 카드의 업데이트 ID를 담는 주소 쿼리 이름 */
export const FROM_PARAM = 'from'

/* 등록 전 */
export const NOT_REGISTERED_NOTICE =
  "아직 릴리스 노트를 등록하지 않았습니다. 왼쪽 타임라인의 '릴리스 노트 등록'을 눌러 주세요."
export const NOT_REGISTERED_RIGHT = '릴리스 노트를 등록하면 여기에서 항목을 결정할 수 있습니다.'
export const NO_ITEMS = '변경 항목이 없습니다.'

/* 카드 머리 */
export const CARD_STATUS_PREFIX = '카드 상태'
export function basisAtText(formatted: string): string {
  return `근거 기준 시각 ${formatted}`
}
export const APPROVE_ALL_LABEL = '모두 승인'
export const APPROVE_ALL_TITLE = '모두 승인'
export const APPROVE_ALL_CONFIRM_TEXT = '아직 결정하지 않은 항목을 모두 고치지 않고 승인합니다.'
export const APPROVE_ALL_CONFIRM_BUTTON = '승인하기'
export const APPROVE_ALL_NONE_PENDING = '아직 결정하지 않은 항목이 없습니다.'

/* 항목 덩어리 */
export const BASIS_PREFIX = '근거'
export const BASIS_CLAUSES_PREFIX = '함께 본 조항'
export const SECTION_OBSERVED = '관측한 사실'
export const SECTION_LINKED = '연결한 변경'
export const SECTION_ACTION = '이번 조치'
export const SECTION_EXPECTED = '예상 문의'
export const SECTION_WATCH = '감시 항목'
export const NO_PAST_ISSUE = '지난 이슈 기록 없음'
export const NO_LINKED_CHANGE = '연결한 변경 없음'
export const LINKED_POSSIBILITY = '관련 가능성'
export const LINKED_POSSIBILITY_NOTE = '단정이 아니라 관련 가능성이 있는 지난 변경입니다.'
export const MANUAL_CLAUSES_NOTE = '매뉴얼상 점검 조항'
export const BASIS_ISSUE_PREFIX = '근거 이슈'
export const BASE_UPDATE_PREFIX = '기준 업데이트'
export const BASE_DATE_PREFIX = '기준일'
export const PRE_CHECK_PREFIX = '사전 확인 요청'
export const TEMPLATES_READY_TEXT = '답변 템플릿: 한국어 · 일본어(한국어 번역 함께)'
export const FULL_TEXT_NOTE = '전문은 오른쪽 단에서 봅니다.'
export const RECORD_PREFIX = '승인 기록'
export const NO_EXPECTED = '예상 문의 없음'
export const SELECT_ITEM_LABEL = '이 항목 보기/결정'
export const SELECTED_ITEM_LABEL = '오른쪽 단에서 보는 중'

export function selectItemAria(title: string): string {
  return `'${title}' 항목 보기/결정`
}

export function linkedChangeText(updateLabel: string, title: string): string {
  return `${updateLabel}의 ${title}`
}

export function inquiryText(n: number): string {
  return `가상 문의 ${n}건`
}

export function inquiryCompareText(basis: number, current: number): string {
  return `근거 기준 가상 문의 ${basis}건 · 현재 ${current}건`
}

/** 후 기간만 다를 때: "JP 근거 기준 10/28 · 정정 뒤 현재 9/28" (04-api 1.5 예) */
export function countCompareText(
  market: string,
  basis: { related: number; total: number },
  current: { related: number; total: number },
): string {
  return `${market} 근거 기준 ${basis.related}/${basis.total} · 정정 뒤 현재 ${current.related}/${current.total}`
}

/** 전 기간이나 판정까지 다를 때: 마켓 뒤 전후 건수·판정을 근거 기준과 현재로 나란히 보여 준다 */
export function countFullCompareText(market: string, basisLine: string, currentLine: string): string {
  return `${market} 근거 기준 ${basisLine} · 정정 뒤 현재 ${currentLine}`
}

/* 결정 패널 */
export const FIELD_LABELS: Record<keyof PrepCardItemEditable, string> = {
  expectedInquiries: '예상 문의(한 줄에 하나씩)',
  preCheckRequest: '사전 확인 요청',
  answerTemplateKo: '답변 템플릿(한국어)',
  answerTemplateJa: '답변 템플릿(일본어)',
  answerTemplateJaKo: '일본어 템플릿의 한국어 번역',
  watchItem: '감시 항목',
}

/** 기록된 본문의 칸 이름. 예상 문의는 목록으로 보여 주므로 입력 안내를 뺀다 */
export const RECORD_FIELD_LABELS: Record<keyof PrepCardItemEditable, string> = {
  ...FIELD_LABELS,
  expectedInquiries: SECTION_EXPECTED,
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
export const ALREADY_DECIDED_ITEM_MESSAGE = '이미 승인된 항목입니다.'
export const SELECT_ITEM_HINT = '가운데에서 항목을 고르면 여기에 보입니다.'

/* 승인·반려 기록 */
export const APPROVED_PLAIN = '승인'
export const APPROVED_EDITED = '수정 후 승인'
export const REJECTED_TITLE = '반려됨'
export const DECIDED_AT_LABEL = '승인 시각'
export const REJECTED_AT_LABEL = '반려 시각'
export const RECORDED_BODY_LABEL = '기록된 본문'
export const REJECT_REASON_RECORD_LABEL = '반려 사유'

/* 근거 이슈 화면 */
export const BASIS_FIXED_NOTICE =
  '근거 기준 시각의 내용입니다. 새 글 넣기와 글 옮기기를 반영하지 않은 고정 데이터 기준입니다.'
export const BACK_TO_PREP_CARD = '준비 카드로 돌아가기'
export const VIEW_CURRENT_ISSUE = '현재 이슈 보기'
export const BASIS_NO_DECISION = '근거 기준 보기에서는 초안을 결정하지 않습니다.'
