import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { isMockMode } from '@/api'
import { useMeta, useResetVisitor } from '@/api/hooks'
import { Badge } from '@/components/Badge'
import { Button } from '@/components/Button'
import { ErrorNotice } from '@/components/Feedback'
import { Modal } from '@/components/Modal'
import { DEFAULT_BANNER, MOCK_MODE_NOTE } from '@/lib/labels'
import { appPath } from './paths'
import { useServerWakeNotice } from './useServerWakeNotice'

export const APP_TITLE = '업데이트 운영 에이전트'
export const WAKE_NOTICE = '서버를 깨우는 중입니다(최대 1분)'
export const RESET_LABEL = '처음으로 되돌리기'
const RESET_CONFIRM_TEXT =
  '이 방문자의 재생 반영, 옮긴 기록, 만든 이슈, 릴리스 노트 등록, 승인 기록, 해결 확인이 모두 지워지고 처음 화면으로 돌아갑니다. 계속할까요?'
const RESET_RUN_LABEL = '되돌리기'
const RESET_RUNNING_LABEL = '되돌리는 중…'
const CANCEL_LABEL = '취소'

/**
 * 위쪽 안내 문구 (NFR-02). meta가 오면 서버 문장을, 기다리는 중이거나 실패하면 같은 뜻의 기본 문장을 쓴다.
 * 모든 화면에 있어야 하므로 "/"의 대기·실패 화면에서도 쓴다.
 */
export function SiteBanner() {
  const meta = useMeta()
  return (
    <p className="border-b border-line bg-tag-yellow-bg px-4 py-1.5 text-xs leading-[1.4] break-words text-tag-yellow-fg">
      {meta.data?.banner ?? DEFAULT_BANNER}
    </p>
  )
}

/**
 * 위쪽 띠 (02-functional-spec 5.1).
 * onReset: 되돌리기에 성공한 직후 부른다. 화면 상태(처리 과정 영역 등)를 처음 방문 상태로 비우는 데 쓴다(4.6).
 */
export function TopBar({ packageId, onReset }: { packageId: string; onReset?: () => void }) {
  const navigate = useNavigate()
  const meta = useMeta()
  const reset = useResetVisitor()
  const slow = useServerWakeNotice()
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
    <header className="shrink-0 bg-side">
      <div className="flex min-h-11 flex-wrap items-center gap-x-4 gap-y-1 border-b border-line px-4 py-1.5">
        <h1 className="text-sm leading-[1.5] font-semibold text-ink">{APP_TITLE}</h1>
        {meta.data && (
          <>
            <label className="flex min-w-0 items-center gap-1 text-sm text-ink">
              <span className="sr-only">앱 선택</span>
              <select
                aria-label="앱 선택"
                value={packageId}
                onChange={(e) => navigate(appPath(e.target.value))}
                className="min-h-9 max-w-full rounded border border-line-strong bg-bg px-2 text-sm text-ink transition-colors duration-100 hover:bg-hover xl:min-h-8"
              >
                {meta.data.apps.map((app) => (
                  <option key={app.packageId} value={app.packageId}>
                    {app.nameKo}
                  </option>
                ))}
              </select>
            </label>
            <span className="text-sm text-sub tabular-nums">데모 기준일 {meta.data.demoDate}</span>
          </>
        )}
        {/* 되돌리기 버튼부터 오른쪽 끝으로 민다. DOM 순서(초점 순서)는 그대로다 */}
        <Button className="ml-auto" onClick={() => setConfirmOpen(true)}>
          {RESET_LABEL}
        </Button>
        {isMockMode && <Badge tone="orange">{MOCK_MODE_NOTE}</Badge>}
        {/* 화면 낭독기가 읽도록 영역은 늘 두고 글자만 넣고 뺀다 */}
        <span
          role="status"
          aria-live="polite"
          data-testid="wake-notice"
          className="text-sm font-medium text-accent"
        >
          {slow && WAKE_NOTICE}
        </span>
      </div>
      <SiteBanner />
      {meta.isError && (
        <div className="border-b border-line bg-bg px-4 py-3">
          <ErrorNotice error={meta.error} onRetry={() => void meta.refetch()} />
        </div>
      )}
      <Modal
        title={RESET_LABEL}
        open={confirmOpen}
        onClose={closeConfirm}
        dismissible={!reset.isPending}
      >
        <div className="space-y-3">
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
    </header>
  )
}
