// 승인·반려 기록 (04-api 1.4 approval, 기능명세서 4.4·5.5).
// recordLabel("티켓 생성됨"/"기록됨")은 승인 기록이 있을 때만 이 컴포넌트가 그린다.

import type { ChannelCounts, DraftApproval, DraftKind, RejectReason } from '@/api/types'
import { Badge } from '@/components/Badge'
import { Callout } from '@/components/Callout'
import { Disclosure } from '@/components/Disclosure'
import { CountLines } from '@/components/CountLines'
import { formatDateTime } from '@/lib/format'
import { severityLabel } from '@/lib/labels'
import {
  QUESTION_EDITABLE_KEYS,
  QUESTION_FIELD_LABEL_KEYS,
  TICKET_EDITABLE_KEYS,
  TICKET_FIELD_LABEL_KEYS,
  inquiryChangeLine,
  postChangeLine,
} from './constants'
import { LockedField } from './fields'
import { useT } from '@/i18n'

function asText(value: unknown): string {
  if (typeof value === 'string') return value
  if (value === null || value === undefined) return ''
  return JSON.stringify(value)
}

/** 기록된 본문: 승인 기록에 저장된 editable 칸(고친 본문 포함)을 칸 이름과 함께 */
function RecordedBody({ kind, editable }: { kind: DraftKind; editable: Record<string, unknown> }) {
  const t = useT()
  const rows =
    kind === 'TICKET'
      ? TICKET_EDITABLE_KEYS.map((key) => ({
          key,
          label: t(TICKET_FIELD_LABEL_KEYS[key]),
          text: key === 'severity' ? severityLabel(t, asText(editable[key])) : asText(editable[key]),
        }))
      : QUESTION_EDITABLE_KEYS.map((key) => ({
          key,
          label: t(QUESTION_FIELD_LABEL_KEYS[key]),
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
  const t = useT()
  if (approval.action === 'REJECT') {
    const reasonLabel =
      rejectReasons?.find((reason) => reason.code === approval.rejectReasonCode)?.label ??
      approval.rejectReasonCode
    return (
      <Callout tone="red" role="group" aria-label={t('draft.rejectedTitle')} className="min-w-0 space-y-1">
        <p className="font-semibold">{t('draft.rejectedTitle')}</p>
        {reasonLabel && (
          <p>
            {t('draft.rejectReasonRecordLabel')}: {reasonLabel}
          </p>
        )}
        {approval.rejectReasonText && (
          <p className="whitespace-pre-wrap">{approval.rejectReasonText}</p>
        )}
        <p className="text-xs">
          {t('draft.rejectedAtLabel')} {formatDateTime(approval.decidedAt)}
        </p>
      </Callout>
    )
  }

  const inquiryChanged =
    currentChannelCounts !== undefined &&
    approval.channelCountsAtDecision.inquiry !== currentChannelCounts.inquiry
  // 명세 4.4가 정한 유일한 화면 계산: 현재 글 수 − 승인 당시 글 수
  const postDiff = approval.postCountNow - approval.postCountAtDecision
  const showCompare = inquiryChanged || postDiff !== 0

  return (
    <Callout tone="green" role="group" aria-label={approval.recordLabel} className="min-w-0 space-y-3">
      <div className="flex flex-wrap items-center gap-1.5">
        <Badge tone="success">{approval.recordLabel}</Badge>
        <span className="font-medium">
          {approval.edited ? t('draft.approvedEdited') : t('draft.approvedPlain')}
        </span>
      </div>
      <p className="text-xs">
        {t('draft.decidedAtLabel')} {formatDateTime(approval.decidedAt)}
      </p>
      <Disclosure summary={t('draft.showRecordedBody')}>
        <section className="space-y-2">
          <h4 className="text-xs font-semibold">{t('draft.recordedBodyLabel')}</h4>
          <RecordedBody kind={kind} editable={approval.body.editable} />
        </section>
      </Disclosure>
      <section className="space-y-1">
        <h4 className="text-xs font-semibold">{t('draft.countsAtDecisionLabel')}</h4>
        <CountLines counts={approval.countsAtDecision} showVersionUnknown />
      </section>
      {showCompare && (
        <section className="space-y-1">
          <h4 className="text-xs font-semibold">{t('draft.atDecisionVsNowLabel')}</h4>
          {inquiryChanged && (
            <p>
              {inquiryChangeLine(
                t,
                approval.channelCountsAtDecision.inquiry,
                currentChannelCounts.inquiry,
              )}
            </p>
          )}
          {postDiff !== 0 && <p>{postChangeLine(t, postDiff)}</p>}
        </section>
      )}
    </Callout>
  )
}
