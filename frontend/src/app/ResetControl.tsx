import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useResetVisitor } from '@/api/hooks'
import { Button } from '@/components/Button'
import { ErrorNotice } from '@/components/Feedback'
import { Modal } from '@/components/Modal'
import { appPath } from './paths'

export const RESET_LABEL = '처음으로 되돌리기'
const RESET_CONFIRM_TEXT =
  '이 방문자의 재생 반영, 옮긴 기록, 만든 이슈, 릴리스 노트 등록, 승인 기록, 해결 확인이 모두 지워지고 처음 화면으로 돌아갑니다. 계속할까요?'
const RESET_RUN_LABEL = '되돌리기'
const RESET_RUNNING_LABEL = '되돌리는 중…'
const CANCEL_LABEL = '취소'

/**
 * "처음으로 되돌리기" 버튼과 확인 창 (02-functional-spec 5.1, 4.6).
 * onReset: 되돌리기에 성공한 직후 부른다. 화면 상태(처리 과정 영역 등)를 처음 방문 상태로 비우는 데 쓴다.
 */
export function ResetControl({
  packageId,
  onReset,
  className = '',
}: {
  packageId: string
  onReset?: () => void
  className?: string
}) {
  const navigate = useNavigate()
  const reset = useResetVisitor()
  const [confirmOpen, setConfirmOpen] = useState(false)

  // 요청 중에는 닫지 않는다. 닫으면 성공 뒤 처음 화면으로 가지 못한다.
  const closeConfirm = () => {
    if (reset.isPending) return
    setConfirmOpen(false)
    reset.reset()
  }

  const runReset = async () => {
    try {
      await reset.mutateAsync()
    } catch {
      // 오류는 reset.error로 창 안에 보이고, 다시 누르면 다시 시도한다
      return
    }
    onReset?.()
    setConfirmOpen(false)
    navigate(appPath(packageId))
  }

  return (
    <>
      <Button size="sm" className={className} onClick={() => setConfirmOpen(true)}>
        {RESET_LABEL}
      </Button>
      <Modal title={RESET_LABEL} open={confirmOpen} onClose={closeConfirm} dismissible={!reset.isPending}>
        <div className="space-y-4">
          <p className="text-sm text-ink">{RESET_CONFIRM_TEXT}</p>
          {reset.isError && <ErrorNotice error={reset.error} />}
          <div className="flex justify-end gap-2">
            <Button disabled={reset.isPending} onClick={closeConfirm}>
              {CANCEL_LABEL}
            </Button>
            <Button variant="danger" disabled={reset.isPending} onClick={() => void runReset()}>
              {reset.isPending ? RESET_RUNNING_LABEL : RESET_RUN_LABEL}
            </Button>
          </div>
        </div>
      </Modal>
    </>
  )
}
