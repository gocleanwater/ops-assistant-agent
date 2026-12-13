// "승인"·"반려" 버튼과 반려 사유 입력 (04-api 1.4, 기능명세서 4.4)

import { useId } from 'react'
import type { RejectReason } from '@/api/types'
import { Button } from '@/components/Button'
import { Callout } from '@/components/Callout'
import { OTHER_REJECT_CODE } from './constants'
import { rejectBlockReason } from './decision'
import { FIELD_LABEL_CLASSES, INPUT_CLASSES } from './fieldStyles'
import { useT } from '@/i18n'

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
  const t = useT()
  const selectId = useId()
  const textId = useId()
  const hintId = useId()
  const blockReason = rejectBlockReason(t, reasonCode, reasonText)

  return (
    <div className="min-w-0 space-y-3">
      <div className="flex flex-wrap gap-2">
        <Button variant="primary" disabled={locked} onClick={onApprove}>
          {pending === 'APPROVE' ? t('draft.sendingLabel') : edited ? t('draft.approveEditedLabel') : t('draft.approveLabel')}
        </Button>
        {!rejectOpen && (
          <Button variant="danger" disabled={locked} onClick={() => onRejectOpenChange(true)}>
            {t('draft.rejectLabel')}
          </Button>
        )}
      </div>

      {rejectOpen && (
        <Callout tone="red" className="min-w-0 space-y-3">
          <div className="space-y-1">
            <label htmlFor={selectId} className={FIELD_LABEL_CLASSES}>
              {t('draft.rejectReasonField')}
            </label>
            <select
              id={selectId}
              value={reasonCode}
              onChange={(e) => onReasonCodeChange(e.target.value)}
              className={`${INPUT_CLASSES} sm:max-w-72`}
            >
              <option value="">{t('draft.rejectReasonPlaceholder')}</option>
              {(rejectReasons ?? []).map((reason) => (
                <option key={reason.code} value={reason.code}>
                  {reason.label}
                </option>
              ))}
            </select>
          </div>
          {reasonCode === OTHER_REJECT_CODE && (
            <div className="space-y-1">
              <label htmlFor={textId} className={FIELD_LABEL_CLASSES}>
                {t('draft.rejectTextField')}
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
              {pending === 'REJECT' ? t('draft.sendingLabel') : t('draft.rejectConfirmLabel')}
            </Button>
            <Button disabled={pending !== null} onClick={() => onRejectOpenChange(false)}>
              {t('draft.cancelLabel')}
            </Button>
          </div>
        </Callout>
      )}
    </div>
  )
}
