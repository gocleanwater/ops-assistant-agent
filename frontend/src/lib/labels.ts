// 서버가 준 값(enum)을 화면 이름으로 바꾼다. 문구는 화면 언어의 사전(@/i18n)에서 꺼낸다.
// 값 변환만 하고 숫자는 다시 세지 않는다.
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
import type { MessageKey, Translate } from '@/i18n'

/** 값 → 사전 키. 표에 없는 값(서버가 새로 보낸 값)은 받은 그대로 보여 준다 */
function lookup(t: Translate, keys: Readonly<Record<string, MessageKey>>, value: string): string {
  return Object.hasOwn(keys, value) ? t(keys[value]) : value
}

const VERDICT_KEYS: Record<Exclude<Verdict, 'OUT_OF_RANGE'>, MessageKey> = {
  INCREASE: 'verdict.INCREASE',
  NO_CHANGE: 'verdict.NO_CHANGE',
  DECREASE: 'verdict.DECREASE',
  LOW_SAMPLE: 'verdict.LOW_SAMPLE',
}

/** 전후 건수 판단 문구. OUT_OF_RANGE는 이유로 두 문구, 이유가 없으면 "비교 불가" */
export function verdictLabel(t: Translate, count: Count): string {
  if (count.verdict === 'OUT_OF_RANGE') {
    if (count.outOfRangeReason === 'COLLECTION') return t('verdict.OUT_OF_RANGE.COLLECTION')
    if (count.outOfRangeReason === 'PROCESSING') return t('verdict.OUT_OF_RANGE.PROCESSING')
    return t('verdict.OUT_OF_RANGE')
  }
  return lookup(t, VERDICT_KEYS, count.verdict)
}

const URGENCY_KEYS: Record<Urgency, MessageKey> = {
  HIGH: 'urgency.HIGH',
  NORMAL: 'urgency.NORMAL',
  LOW: 'urgency.LOW',
}

/** 이슈·글의 긴급도 배지 글자. 티켓의 심각도(severityLabel)와 섞지 않는다. */
export function urgencyLabel(t: Translate, urgency: Urgency | null): string {
  return urgency === null ? t('common.noUrgency') : lookup(t, URGENCY_KEYS, urgency)
}

/** 심각도 값 → 사전 키. 심각도 선택지(초안 화면)도 이 표를 쓴다 */
export const SEVERITY_KEYS: Record<'HIGH' | 'MEDIUM' | 'LOW', MessageKey> = {
  HIGH: 'severity.HIGH',
  MEDIUM: 'severity.MEDIUM',
  LOW: 'severity.LOW',
}

/** 티켓의 심각도 제안. 모르는 값은 받은 그대로 보여 준다. */
export function severityLabel(t: Translate, severity: Severity): string {
  return t('severity.suggestion', { name: lookup(t, SEVERITY_KEYS, severity) })
}

const TYPE_KEYS: Record<TypeLabel, MessageKey> = {
  BUG: 'type.BUG',
  ACCOUNT: 'type.ACCOUNT',
  REPORT: 'type.REPORT',
  OTHER: 'type.OTHER',
}

export function typeLabel(t: Translate, type: TypeLabel | null): string {
  return type === null ? t('common.noType') : lookup(t, TYPE_KEYS, type)
}

const HOLD_REASON_KEYS: Record<HoldReason, MessageKey> = {
  SYMPTOM_UNKNOWN: 'holdReason.SYMPTOM_UNKNOWN',
  STAGE_UNKNOWN: 'holdReason.STAGE_UNKNOWN',
  APP_UNKNOWN: 'holdReason.APP_UNKNOWN',
  INVALID_OUTPUT: 'holdReason.INVALID_OUTPUT',
  PROCESS_FAILED: 'holdReason.PROCESS_FAILED',
  NEW_ISSUE_CANDIDATE: 'holdReason.NEW_ISSUE_CANDIDATE',
}
export function holdReasonLabel(t: Translate, reason: HoldReason): string {
  return lookup(t, HOLD_REASON_KEYS, reason)
}

const UPDATE_STATUS_KEYS: Record<UpdateStatus, MessageKey> = {
  PLANNED: 'updateStatus.PLANNED',
  WATCHING: 'updateStatus.WATCHING',
  CLOSED: 'updateStatus.CLOSED',
  DATE_UNKNOWN: 'updateStatus.DATE_UNKNOWN',
}
export function updateStatusLabel(t: Translate, status: UpdateStatus): string {
  return lookup(t, UPDATE_STATUS_KEYS, status)
}

const ISSUE_STATUS_KEYS: Record<IssueStatus, MessageKey> = {
  OPEN: 'issueStatus.OPEN',
  TICKET_APPROVED: 'issueStatus.TICKET_APPROVED',
  RESOLVED: 'issueStatus.RESOLVED',
  ANSWERED: 'issueStatus.ANSWERED',
}
export function issueStatusLabel(t: Translate, status: IssueStatus): string {
  return lookup(t, ISSUE_STATUS_KEYS, status)
}

const DRAFT_STATUS_KEYS: Record<DraftStatus, MessageKey> = {
  PENDING: 'draftStatus.PENDING',
  APPROVED: 'draftStatus.APPROVED',
  REJECTED: 'draftStatus.REJECTED',
  CANCELLED: 'draftStatus.CANCELLED',
}
export function draftStatusLabel(t: Translate, status: DraftStatus): string {
  return lookup(t, DRAFT_STATUS_KEYS, status)
}

const DRAFT_KIND_KEYS: Record<DraftKind, MessageKey> = {
  TICKET: 'draftKind.TICKET',
  QUESTION: 'draftKind.QUESTION',
}
export function draftKindLabel(t: Translate, kind: DraftKind): string {
  return lookup(t, DRAFT_KIND_KEYS, kind)
}

const BASIS_TYPE_KEYS: Record<BasisType, MessageKey> = {
  PAST_ISSUE: 'basisType.PAST_ISSUE',
  MANUAL: 'basisType.MANUAL',
  NONE: 'basisType.NONE',
}
export function basisTypeLabel(t: Translate, basis: BasisType): string {
  return lookup(t, BASIS_TYPE_KEYS, basis)
}

const PREP_CARD_STATUS_KEYS: Record<PrepCardStatus, MessageKey> = {
  IN_PROGRESS: 'prepCardStatus.IN_PROGRESS',
  READY: 'prepCardStatus.READY',
  REJECTED: 'prepCardStatus.REJECTED',
}
export function prepCardStatusLabel(t: Translate, status: PrepCardStatus): string {
  return lookup(t, PREP_CARD_STATUS_KEYS, status)
}

const LANG_KEYS: Record<string, MessageKey> = { ko: 'lang.ko', ja: 'lang.ja' }
/** 글의 언어 이름 */
export function langLabel(t: Translate, lang: Lang): string {
  return lookup(t, LANG_KEYS, lang)
}

// 변경 항목 종류의 이름은 문서에 없어 임시로 정했다. 모르는 값은 그대로 보여 준다.
const CHANGE_KIND_KEYS: Record<string, MessageKey> = {
  GACHA: 'changeKind.GACHA',
  EVENT: 'changeKind.EVENT',
  FEATURE: 'changeKind.FEATURE',
  BUGFIX: 'changeKind.BUGFIX',
}
export function changeKindLabel(t: Translate, kind: string): string {
  return lookup(t, CHANGE_KIND_KEYS, kind)
}
