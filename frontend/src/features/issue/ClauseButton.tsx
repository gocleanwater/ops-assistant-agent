import type { ClauseRef } from '@/api/types'
import { Button } from '@/components/Button'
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
    <Button
      type="button"
      variant="link"
      size="sm"
      aria-label={clauseButtonLabel(clause.number)}
      onClick={() => onOpen(clause.id)}
    >
      {clause.number}
    </Button>
  )
}
