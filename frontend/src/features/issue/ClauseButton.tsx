import type { ClauseRef } from '@/api/types'
import { clauseButtonLabel } from './text'

/** 근거 조항 번호 버튼. 누르면 원문 창을 연다. */
export function ClauseButton({
  clause,
  onOpen,
}: {
  clause: ClauseRef
  onOpen: (clauseId: string) => void
}) {
  return (
    <button
      type="button"
      aria-label={clauseButtonLabel(clause.number)}
      onClick={() => onOpen(clause.id)}
      className="inline-flex min-h-8 items-center rounded-md border border-indigo-300 bg-indigo-50 px-2 text-xs font-medium text-indigo-800 hover:bg-indigo-100"
    >
      {clause.number}
    </button>
  )
}
