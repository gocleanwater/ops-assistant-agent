// 화면이 쓰는 한국어 이름을 한 곳에 모은다. 값 변환만 하고 숫자는 다시 세지 않는다.
// 근거: docs/planning/04-api.md 0.3, docs/planning/02-functional-spec.md 2장·5장

import type {
  BasisType,
  Count,
  DraftKind,
  DraftStatus,
  HoldReason,
  IssueStatus,
  Lang,
  PrepCardStatus,
  Severity,
  TypeLabel,
  Urgency,
  UpdateStatus,
  Verdict,
} from '@/api/types'

/* 고정 문구 */
export const SYNTHETIC_BADGE = '데모용 가상 데이터'
export const REAL_REVIEW_BADGE = '실제 리뷰(구글 플레이)'
export const ESTIMATED_DATE_NOTE = '추정 출시일(첫 리뷰 기준)'
export const STALE_NOTE = '정정 전 기준 · 다시 계산하지 않음'
export const HAS_SYNTHETIC_NOTE = '가상 글 포함'
export const MOVED_REASON = '운영자가 옮김'
export const NO_INFO = '확인된 정보 없음'
export const NO_BASE_UPDATE = '기준 업데이트 없음'
export const MACHINE_TRANSLATION = '기계 번역'
export const MOCK_MODE_NOTE = '가짜 응답 모드 · 글 본문은 자리 채움 문장입니다'
/** 위쪽 안내 문구(NFR-02). GET /meta를 기다리거나 실패했을 때 서버 문장 대신 쓴다 */
export const DEFAULT_BANNER =
  '앱 리뷰만 실제 데이터이고, 문의·업데이트 내용·업무 매뉴얼은 데모용 가상 데이터입니다. 실제 ENSAPIA의 기록이나 규정이 아닙니다.'

export const NO_URGENCY = '긴급도 없음'
export const NO_TYPE = '유형 없음'
export const VERSION_UNKNOWN = '버전 미상'

const VERDICT_LABELS: Record<Exclude<Verdict, 'OUT_OF_RANGE'>, string> = {
  INCREASE: '증가',
  NO_CHANGE: '변화 없음',
  DECREASE: '감소',
  LOW_SAMPLE: '판단 보류(표본 부족)',
}

/** 전후 건수 판단 문구. OUT_OF_RANGE는 이유로 두 문구, 이유가 없으면 "비교 불가" */
export function verdictLabel(count: Count): string {
  if (count.verdict === 'OUT_OF_RANGE') {
    if (count.outOfRangeReason === 'COLLECTION') return '비교 불가(수집 기간 부족)'
    if (count.outOfRangeReason === 'PROCESSING') return '비교 불가(처리 범위 밖)'
    return '비교 불가'
  }
  return VERDICT_LABELS[count.verdict] ?? count.verdict
}

/** 이슈·글의 긴급도 배지 글자. 티켓의 심각도(severityLabel)와 섞지 않는다. */
export function urgencyLabel(urgency: Urgency | null): string {
  switch (urgency) {
    case 'HIGH':
      return '긴급 높음'
    case 'NORMAL':
      return '긴급 보통'
    case 'LOW':
      return '긴급 낮음'
    default:
      return NO_URGENCY
  }
}

/** 티켓의 심각도 제안. 모르는 값은 받은 그대로 보여 준다. */
export function severityLabel(severity: Severity): string {
  const name =
    severity === 'HIGH' ? '높음' : severity === 'MEDIUM' ? '중간' : severity === 'LOW' ? '낮음' : severity
  return `심각도 제안: ${name}`
}

export function typeLabel(type: TypeLabel | null): string {
  switch (type) {
    case 'BUG':
      return '버그'
    case 'ACCOUNT':
      return '계정·정지'
    case 'REPORT':
      return '신고 관련'
    case 'OTHER':
      return '그 외'
    default:
      return NO_TYPE
  }
}

const HOLD_REASON_LABELS: Record<HoldReason, string> = {
  SYMPTOM_UNKNOWN: '증상 불명',
  STAGE_UNKNOWN: '발생 단계 불명',
  APP_UNKNOWN: '앱 불명',
  INVALID_OUTPUT: '출력 검증 실패',
  PROCESS_FAILED: '처리 실패',
}
export function holdReasonLabel(reason: HoldReason): string {
  return HOLD_REASON_LABELS[reason] ?? reason
}

const UPDATE_STATUS_LABELS: Record<UpdateStatus, string> = {
  PLANNED: '예정',
  WATCHING: '출시됨(감시 중)',
  CLOSED: '마감',
  DATE_UNKNOWN: '출시일 알 수 없음',
}
export function updateStatusLabel(status: UpdateStatus): string {
  return UPDATE_STATUS_LABELS[status] ?? status
}

const ISSUE_STATUS_LABELS: Record<IssueStatus, string> = {
  OPEN: '열림',
  TICKET_APPROVED: '티켓 승인됨',
  RESOLVED: '수정됨',
  ANSWERED: '답변 완료',
}
export function issueStatusLabel(status: IssueStatus): string {
  return ISSUE_STATUS_LABELS[status] ?? status
}

const DRAFT_STATUS_LABELS: Record<DraftStatus, string> = {
  PENDING: '승인 대기',
  APPROVED: '승인됨',
  REJECTED: '반려됨',
  CANCELLED: '취소됨',
}
export function draftStatusLabel(status: DraftStatus): string {
  return DRAFT_STATUS_LABELS[status] ?? status
}

const DRAFT_KIND_LABELS: Record<DraftKind, string> = {
  TICKET: '개발팀 티켓 초안',
  QUESTION: '확인 질문 초안',
}
export function draftKindLabel(kind: DraftKind): string {
  return DRAFT_KIND_LABELS[kind] ?? kind
}

const BASIS_TYPE_LABELS: Record<BasisType, string> = {
  PAST_ISSUE: '지난 이슈',
  MANUAL: '매뉴얼상 점검',
  NONE: '근거 없음: 일반 점검',
}
export function basisTypeLabel(basis: BasisType): string {
  return BASIS_TYPE_LABELS[basis] ?? basis
}

const PREP_CARD_STATUS_LABELS: Record<PrepCardStatus, string> = {
  IN_PROGRESS: '진행 중',
  READY: '준비됨',
  REJECTED: '반려됨',
}
export function prepCardStatusLabel(status: PrepCardStatus): string {
  return PREP_CARD_STATUS_LABELS[status] ?? status
}

export function langLabel(lang: Lang): string {
  return lang === 'ja' ? '일본어' : lang === 'ko' ? '한국어' : lang
}

// 변경 항목 종류의 한국어 이름은 문서에 없어 임시로 정했다. 모르는 값은 그대로 보여 준다.
const CHANGE_KIND_LABELS: Record<string, string> = {
  GACHA: '가챠',
  EVENT: '이벤트',
  FEATURE: '기능',
  BUGFIX: '버그 수정',
}
export function changeKindLabel(kind: string): string {
  return CHANGE_KIND_LABELS[kind] ?? kind
}
