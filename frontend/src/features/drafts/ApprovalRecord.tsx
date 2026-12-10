// 승인·반려 기록 (04-api 1.4 approval, 기능명세서 4.4·5.5).
// recordLabel("티켓 생성됨"/"기록됨")은 승인 기록이 있을 때만 이 컴포넌트가 그린다.

import type { ChannelCounts, DraftApproval, DraftKind, RejectReason } from '@/api/types'
import { Badge } from '@/components/Badge'
import { CountLines } from '@/components/CountLines'
import { formatDateTime } from '@/lib/format'
import { severityLabel } from '@/lib/labels'
import {
  APPROVED_EDITED,
  APPROVED_PLAIN,
  AT_DECISION_VS_NOW_LABEL,
  COUNTS_AT_DECISION_LABEL,
  DECIDED_AT_LABEL,
  QUESTION_EDITABLE_KEYS,
  QUESTION_FIELD_LABELS,
  RECORDED_BODY_LABEL,
  REJECTED_AT_LABEL,
  REJECTED_TITLE,
  REJECT_REASON_RECORD_LABEL,
  TICKET_EDITABLE_KEYS,
  TICKET_FIELD_LABELS,
  inquiryChangeLine,
  postChangeLine,
} from './constants'
import { LockedField } from './fields'

function asText(value: unknown): string {
  if (typeof value === 'string') return value
  if (value === null || value === undefined) return ''
  return JSON.stringify(value)
}

/** 기록된 본문: 승인 기록에 저장된 editable 칸(고친 본문 포함)을 칸 이름과 함께 */
function RecordedBody({ kind, editable }: { kind: DraftKind; editable: Record<string, unknown> }) {
  const rows =
    kind === 'TICKET'
      ? TICKET_EDITABLE_KEYS.map((key) => ({
          key,
          label: TICKET_FIELD_LABELS[key],
          text: key === 'severity' ? severityLabel(asText(editable[key])) : asText(editable[key]),
        }))
      : QUESTION_EDITABLE_KEYS.map((key) => ({
          key,
          label: QUESTION_FIELD_LABELS[key],
          text: asText(editable[key]),
        }))
  return (
    <div className="space-y-2">
      {rows.map((row) => (
        <LockedField key={row.key} label={row.label}>
          <p className="whitespace-pre-wrap">{row.text}</p>
        </LockedField>
      ))}
    </div>
  )
}

export function ApprovalRecord({
  kind,
  approval,
  currentChannelCounts,
  rejectReasons,
}: {
  kind: DraftKind
  approval: DraftApproval
  /** 이슈의 현재 채널별 건수(1.3). 아직 없으면 문의 비교 줄을 그리지 않는다 */
  currentChannelCounts: ChannelCounts | undefined
  rejectReasons: RejectReason[] | undefined
}) {
  if (approval.action === 'REJECT') {
    const reasonLabel =
      rejectReasons?.find((reason) => reason.code === approval.rejectReasonCode)?.label ??
      approval.rejectReasonCode
    return (
      <div
        role="group"
        aria-label={REJECTED_TITLE}
        className="min-w-0 space-y-1 rounded-md border border-gray-300 bg-gray-50 p-2 text-sm break-words"
      >
        <p className="font-semibold text-gray-800">{REJECTED_TITLE}</p>
        {reasonLabel && (
          <p>
            {REJECT_REASON_RECORD_LABEL}: {reasonLabel}
          </p>
        )}
        {approval.rejectReasonText && (
          <p className="whitespace-pre-wrap">{approval.rejectReasonText}</p>
        )}
        <p className="text-xs text-gray-600">
          {REJECTED_AT_LABEL} {formatDateTime(approval.decidedAt)}
        </p>
      </div>
    )
  }

  const inquiryChanged =
    currentChannelCounts !== undefined &&
    approval.channelCountsAtDecision.inquiry !== currentChannelCounts.inquiry
  // 명세 4.4가 정한 유일한 화면 계산: 현재 글 수 − 승인 당시 글 수
  const postDiff = approval.postCountNow - approval.postCountAtDecision
  const showCompare = inquiryChanged || postDiff !== 0

  return (
    <div
      role="group"
      aria-label={approval.recordLabel}
      className="min-w-0 space-y-3 rounded-md border border-green-300 bg-green-50 p-2 text-sm break-words"
    >
      <div className="flex flex-wrap items-center gap-1.5">
        <Badge tone="success">{approval.recordLabel}</Badge>
        <span className="font-medium text-gray-800">
          {approval.edited ? APPROVED_EDITED : APPROVED_PLAIN}
        </span>
      </div>
      <p className="text-xs text-gray-700">
        {DECIDED_AT_LABEL} {formatDateTime(approval.decidedAt)}
      </p>
      <section className="space-y-2">
        <h4 className="text-xs font-semibold text-gray-700">{RECORDED_BODY_LABEL}</h4>
        <RecordedBody kind={kind} editable={approval.body.editable} />
      </section>
      <section className="space-y-1">
        <h4 className="text-xs font-semibold text-gray-700">{COUNTS_AT_DECISION_LABEL}</h4>
        <CountLines counts={approval.countsAtDecision} showVersionUnknown />
      </section>
      {showCompare && (
        <section className="space-y-1">
          <h4 className="text-xs font-semibold text-gray-700">{AT_DECISION_VS_NOW_LABEL}</h4>
          {inquiryChanged && (
            <p>
              {inquiryChangeLine(
                approval.channelCountsAtDecision.inquiry,
                currentChannelCounts.inquiry,
              )}
            </p>
          )}
          {postDiff !== 0 && <p>{postChangeLine(postDiff)}</p>}
        </section>
      )}
    </div>
  )
}
