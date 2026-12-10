import { ApiError, LOAD_FAILED_MESSAGE } from '@/api/client'
import { STALE_NOTE } from '@/lib/labels'
import { Button } from './Button'

export function LoadingBlock({ label = '불러오는 중…' }: { label?: string }) {
  return (
    <div role="status" className="p-4 text-sm text-gray-500">
      {label}
    </div>
  )
}

export function ErrorNotice({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const message = error instanceof ApiError ? error.message : LOAD_FAILED_MESSAGE
  return (
    <div role="alert" className="space-y-2 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
      <p className="break-words">{message}</p>
      {onRetry && (
        <Button onClick={onRetry}>다시 시도</Button>
      )}
    </div>
  )
}

export function StaleNote() {
  return <span className="text-xs text-gray-500">{STALE_NOTE}</span>
}
