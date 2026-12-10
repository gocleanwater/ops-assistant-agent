// 준비 카드 항목의 승인·반려 기록 (04-api 1.5 approval, 기능명세서 2.5).
// 기록 이름("준비됨", "요청 기록됨")은 서버가 준 recordLabels를 승인 기록이 있을 때만 그린다.

import type { PrepCardItemApproval, RejectReason } from '@/api/types'
import { Badge } from '@/components/Badge'
import { formatDateTime } from '@/lib/format'
import {
  APPROVED_EDITED,
  APPROVED_PLAIN,
  DECIDED_AT_LABEL,
  EDITABLE_KEYS,
  RECORD_FIELD_LABELS,
  RECORDED_BODY_LABEL,
  REJECTED_AT_LABEL,
  REJECTED_TITLE,
  REJECT_REASON_RECORD_LABEL,
} from './text'

function RecordedValue({ value }: { value: unknown }) {
  if (Array.isArray(value)) {
    return (
      <ul className="list-disc space-y-0.5 pl-5">
        {value.map((line, i) => (
          <li key={`${i}-${String(line)}`}>{String(line)}</li>
        ))}
      </ul>
    )
  }
  const text = typeof value === 'string' ? value : value == null ? '' : JSON.stringify(value)
  return <p className="whitespace-pre-wrap">{text}</p>
}

export function PrepItemRecord({
  approval,
  rejectReasons,
}: {
  approval: PrepCardItemApproval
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

  const editable = approval.body.editable
  return (
    <div
      role="group"
      aria-label={approval.recordLabels.join(' · ') || APPROVED_PLAIN}
      className="min-w-0 space-y-3 rounded-md border border-green-300 bg-green-50 p-2 text-sm break-words"
    >
      <div className="flex flex-wrap items-center gap-1.5">
        {approval.recordLabels.map((label) => (
          <Badge key={label} tone="success">
            {label}
          </Badge>
        ))}
        <span className="font-medium text-gray-800">
          {approval.edited ? APPROVED_EDITED : APPROVED_PLAIN}
        </span>
      </div>
      <p className="text-xs text-gray-700">
        {DECIDED_AT_LABEL} {formatDateTime(approval.decidedAt)}
      </p>
      <section className="space-y-2">
        <h4 className="text-xs font-semibold text-gray-700">{RECORDED_BODY_LABEL}</h4>
        {EDITABLE_KEYS.filter((key) => key in editable).map((key) => (
          <div key={key} className="min-w-0 space-y-1">
            <p className="text-xs font-medium text-gray-600">{RECORD_FIELD_LABELS[key]}</p>
            <RecordedValue value={editable[key]} />
          </div>
        ))}
      </section>
    </div>
  )
}
