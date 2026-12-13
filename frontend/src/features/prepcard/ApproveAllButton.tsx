// "모두 승인": 아직 PENDING인 항목을 고치지 않고 모두 승인한다 (04-api 1.5 approve-all).
// 확인을 한 번 받는다. 항목 수는 화면에서 세지 않고 문구에서 숫자를 뺐다.

import { useRef, useState } from 'react'
import { useApproveAllPrepCard } from '@/api/hooks'
import type { RegisteredPrepCard } from '@/api/types'
import { Button } from '@/components/Button'
import { ErrorNotice } from '@/components/Feedback'
import { Modal } from '@/components/Modal'
import { CANCEL_LABEL, SENDING_LABEL } from '@/features/drafts/constants'
import {
  APPROVE_ALL_CONFIRM_BUTTON,
  APPROVE_ALL_CONFIRM_TEXT,
  APPROVE_ALL_LABEL,
  APPROVE_ALL_NONE_PENDING,
  APPROVE_ALL_TITLE,
  CLOSE_LABEL,
  approveAllBlockedText,
} from './text'

export function ApproveAllButton({
  card,
  packageId,
  refetching,
  unsavedTitles,
}: {
  card: RegisteredPrepCard
  packageId: string
  refetching: boolean
  /** 고친 글이 남아 있는 승인 대기 항목의 이름. 하나라도 있으면 승인 요청을 보내지 않고 안내만 한다 */
  unsavedTitles: readonly string[]
}) {
  const approveAll = useApproveAllPrepCard(packageId, card.updateId)
  const [open, setOpen] = useState(false)
  const [error, setError] = useState<unknown>(null)
  /** 누르는 즉시 잠가 연타로 두 번 보내지 않게 한다 */
  const sendingRef = useRef(false)
  const hasPending = card.items.some((item) => item.status === 'PENDING')
  const busy = approveAll.isPending

  const blocked = unsavedTitles.length > 0

  async function confirm() {
    if (sendingRef.current || blocked) return
    sendingRef.current = true
    setError(null)
    try {
      await approveAll.mutateAsync(card.id)
      setOpen(false)
    } catch (e) {
      // 409 NOT_REGISTERED 등은 서버 문장을 그대로 보여 준다. 훅이 카드를 다시 불러온다.
      setError(e)
    } finally {
      sendingRef.current = false
    }
  }

  return (
    <>
      <Button
        variant="primary"
        disabled={!hasPending || busy || refetching}
        title={hasPending ? undefined : APPROVE_ALL_NONE_PENDING}
        onClick={() => {
          setError(null)
          setOpen(true)
        }}
      >
        {APPROVE_ALL_LABEL}
      </Button>
      <Modal title={APPROVE_ALL_TITLE} open={open} dismissible={!busy} onClose={() => setOpen(false)}>
        {blocked ? (
          <div className="space-y-3 text-sm">
            <p role="alert" className="break-words text-ink">
              {approveAllBlockedText(unsavedTitles)}
            </p>
            <div className="flex justify-end">
              <Button onClick={() => setOpen(false)}>{CLOSE_LABEL}</Button>
            </div>
          </div>
        ) : (
        <div className="space-y-3 text-sm">
          <p className="text-ink">{APPROVE_ALL_CONFIRM_TEXT}</p>
          {error !== null && <ErrorNotice error={error} />}
          {/* DOM 순서(승인하기 → 취소)는 그대로 두고, 배치로만 취소 왼쪽 · 주 버튼 오른쪽 (DESIGN 6.8) */}
          <div className="flex flex-row-reverse flex-wrap justify-start gap-2">
            <Button variant="primary" disabled={busy} onClick={() => void confirm()}>
              {busy ? SENDING_LABEL : APPROVE_ALL_CONFIRM_BUTTON}
            </Button>
            <Button disabled={busy} onClick={() => setOpen(false)}>
              {CANCEL_LABEL}
            </Button>
          </div>
        </div>
        )}
      </Modal>
    </>
  )
}
