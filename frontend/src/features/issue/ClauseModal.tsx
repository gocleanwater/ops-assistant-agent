import { useClause } from '@/api/hooks'
import { SyntheticBadge } from '@/components/Badge'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { Modal } from '@/components/Modal'
import { useT } from '@/i18n'

/** 근거 조항 번호를 누르면 뜨는 원문 창 */
export function ClauseModal({
  clauseId,
  onClose,
}: {
  clauseId: string | null
  onClose: () => void
}) {
  const t = useT()
  const clause = useClause(clauseId)
  return (
    <Modal title={t('clauseModal.clauseModalTitle')} open={clauseId !== null} onClose={onClose}>
      {clause.isError ? (
        <ErrorNotice error={clause.error} onRetry={() => void clause.refetch()} />
      ) : !clause.data ? (
        <LoadingBlock />
      ) : (
        <div className="space-y-2">
          <p className="flex flex-wrap items-center gap-2 text-sm font-semibold text-ink">
            <span>{clause.data.number}</span>
            <span>{clause.data.title}</span>
            {clause.data.synthetic && <SyntheticBadge />}
          </p>
          <p className="text-body whitespace-pre-wrap text-ink">{clause.data.body}</p>
        </div>
      )}
    </Modal>
  )
}
