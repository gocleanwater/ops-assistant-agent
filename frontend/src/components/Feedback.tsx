import { ApiError, LOAD_FAILED_MESSAGE } from '@/api/client'
import { STALE_NOTE } from '@/lib/labels'
import { Button } from './Button'

/** 불러오는 중: 회색 글자 한 줄 (DESIGN 6.10) */
export function LoadingBlock({ label = '불러오는 중…' }: { label?: string }) {
  return (
    <div role="status" className="py-2 text-sm text-sub">
      {label}
    </div>
  )
}

/** 실패: 연한 빨강 안내 상자 + 서버가 준 문구 + 보조 버튼 "다시 시도" (DESIGN 6.10) */
export function ErrorNotice({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const message = error instanceof ApiError ? error.message : LOAD_FAILED_MESSAGE
  return (
    <div
      role="alert"
      className="space-y-2 rounded-md bg-tag-red-bg px-4 py-3 text-sm text-tag-red-fg"
    >
      <p className="break-words">{message}</p>
      {onRetry && <Button onClick={onRetry}>다시 시도</Button>}
    </div>
  )
}

/**
 * "정정 전 기준 · 다시 계산하지 않음": 회색 안내 상자.
 * 구역 제목 옆(aside)에도 놓이므로 줄 안에 들어가는 작은 상자(span)로 둔다.
 */
export function StaleNote() {
  return (
    <span className="inline-block max-w-full rounded-md bg-field px-3 py-1.5 text-xs text-sub break-words">
      {STALE_NOTE}
    </span>
  )
}
