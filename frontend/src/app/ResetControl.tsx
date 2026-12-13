import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useResetVisitor } from '@/api/hooks'
import { Button } from '@/components/Button'
import { ErrorNotice } from '@/components/Feedback'
import { Modal } from '@/components/Modal'
import { appPath } from './paths'
import { useT } from '@/i18n'

/**
 * "처음으로 되돌리기" 버튼과 확인 창 (02-functional-spec 5.1, 4.6).
 * onResetStart: 되돌리기 요청을 보내기 직전에 부른다. 진행 중인 재생과 모두 넣기를 먼저 멈춰,
 *   되돌리는 동안 끝난 재생이 되돌린 새 상태에 다시 반영되지 않게 한다.
 * onReset: 되돌리기에 성공한 직후 부른다. 화면 상태(처리 과정 영역 등)를 처음 방문 상태로 비우는 데 쓴다.
 */
export function ResetControl({
  packageId,
  onResetStart,
  onReset,
  className = '',
}: {
  packageId: string
  onResetStart?: () => void
  onReset?: () => void
  className?: string
}) {
  const t = useT()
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
    onResetStart?.()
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
        {t('reset.resetLabel')}
      </Button>
      <Modal title={t('reset.resetLabel')} open={confirmOpen} onClose={closeConfirm} dismissible={!reset.isPending}>
        <div className="space-y-4">
          <p className="text-sm text-ink">{t('reset.resetConfirmText')}</p>
          {reset.isError && <ErrorNotice error={reset.error} />}
          <div className="flex justify-end gap-2">
            <Button disabled={reset.isPending} onClick={closeConfirm}>
              {t('reset.cancelLabel')}
            </Button>
            <Button variant="danger" disabled={reset.isPending} onClick={() => void runReset()}>
              {reset.isPending ? t('reset.resetRunningLabel') : t('reset.resetRunLabel')}
            </Button>
          </div>
        </div>
      </Modal>
    </>
  )
}
