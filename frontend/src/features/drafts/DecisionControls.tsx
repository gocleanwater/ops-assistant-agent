// "승인"·"반려" 버튼과 반려 사유 입력 (04-api 1.4, 기능명세서 4.4)

import { useId } from 'react'
import type { RejectReason } from '@/api/types'
import { Button } from '@/components/Button'
import { Callout } from '@/components/Callout'
import {
  APPROVE_EDITED_LABEL,
  APPROVE_LABEL,
  CANCEL_LABEL,
  OTHER_REJECT_CODE,
  REJECT_CONFIRM_LABEL,
  REJECT_LABEL,
  REJECT_REASON_FIELD,
  REJECT_REASON_PLACEHOLDER,
  REJECT_TEXT_FIELD,
  SENDING_LABEL,
} from './constants'
import { rejectBlockReason } from './decision'

const INPUT_CLASSES =
  'block w-full min-w-0 rounded border border-line-strong bg-bg px-2 py-1.5 text-sm leading-[1.5] text-ink focus:border-accent'

export type PendingAction = 'APPROVE' | 'REJECT' | null

export function DecisionControls({
  edited,
  locked,
  pending,
  onApprove,
  rejectOpen,
  onRejectOpenChange,
  rejectReasons,
  reasonCode,
  onReasonCodeChange,
  reasonText,
  onReasonTextChange,
  onRejectConfirm,
}: {
  /** 고친 칸이 있으면 버튼 글자가 "수정 후 승인" */
  edited: boolean
  /** 요청 중이거나 초안을 다시 불러오는 중 */
  locked: boolean
  pending: PendingAction
  onApprove: () => void
  rejectOpen: boolean
  onRejectOpenChange: (open: boolean) => void
  rejectReasons: RejectReason[] | undefined
  reasonCode: string
  onReasonCodeChange: (code: string) => void
  reasonText: string
  onReasonTextChange: (text: string) => void
  onRejectConfirm: () => void
}) {
  const selectId = useId()
  const textId = useId()
  const hintId = useId()
  const blockReason = rejectBlockReason(reasonCode, reasonText)

  return (
    <div className="min-w-0 space-y-3">
      <div className="flex flex-wrap gap-2">
        <Button variant="primary" disabled={locked} onClick={onApprove}>
          {pending === 'APPROVE' ? SENDING_LABEL : edited ? APPROVE_EDITED_LABEL : APPROVE_LABEL}
        </Button>
        {!rejectOpen && (
          <Button variant="danger" disabled={locked} onClick={() => onRejectOpenChange(true)}>
            {REJECT_LABEL}
          </Button>
        )}
      </div>

      {rejectOpen && (
        <Callout tone="red" className="min-w-0 space-y-3">
          <div className="space-y-1">
            <label htmlFor={selectId} className="block text-xs leading-[1.4] text-sub">
              {REJECT_REASON_FIELD}
            </label>
            <select
              id={selectId}
              value={reasonCode}
              onChange={(e) => onReasonCodeChange(e.target.value)}
              className={INPUT_CLASSES}
            >
              <option value="">{REJECT_REASON_PLACEHOLDER}</option>
              {(rejectReasons ?? []).map((reason) => (
                <option key={reason.code} value={reason.code}>
                  {reason.label}
                </option>
              ))}
            </select>
          </div>
          {reasonCode === OTHER_REJECT_CODE && (
            <div className="space-y-1">
              <label htmlFor={textId} className="block text-xs leading-[1.4] text-sub">
                {REJECT_TEXT_FIELD}
              </label>
              <textarea
                id={textId}
                rows={2}
                required
                value={reasonText}
                onChange={(e) => onReasonTextChange(e.target.value)}
                className={INPUT_CLASSES}
              />
            </div>
          )}
          {blockReason && (
            <p id={hintId} className="text-xs text-tag-red-fg">
              {blockReason}
            </p>
          )}
          <div className="flex flex-wrap gap-2">
            <Button
              variant="danger"
              disabled={locked || blockReason !== null}
              aria-describedby={blockReason ? hintId : undefined}
              onClick={onRejectConfirm}
            >
              {pending === 'REJECT' ? SENDING_LABEL : REJECT_CONFIRM_LABEL}
            </Button>
            <Button disabled={pending !== null} onClick={() => onRejectOpenChange(false)}>
              {CANCEL_LABEL}
            </Button>
          </div>
        </Callout>
      )}
    </div>
  )
}
