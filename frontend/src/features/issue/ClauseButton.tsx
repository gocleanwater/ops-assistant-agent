import type { ClauseRef } from '@/api/types'
import { Button } from '@/components/Button'
import { clauseButtonLabel } from './text'
import { useT } from '@/i18n'

/** 근거 조항 번호 버튼. 누르면 원문 창을 연다. */
export function ClauseButton({
  clause,
  onOpen,
}: {
  clause: ClauseRef
  onOpen: (clauseId: string) => void
}) {
  const t = useT()
  return (
    <Button
      type="button"
      variant="link"
      size="sm"
      aria-label={clauseButtonLabel(t, clause.number)}
      onClick={() => onOpen(clause.id)}
    >
      {clause.number}
    </Button>
  )
}
