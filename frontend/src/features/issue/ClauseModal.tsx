import { useClause } from '@/api/hooks'
import { SyntheticBadge } from '@/components/Badge'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { Modal } from '@/components/Modal'

const CLAUSE_MODAL_TITLE = '매뉴얼 조항 원문'

/** 근거 조항 번호를 누르면 뜨는 원문 창 */
export function ClauseModal({
  clauseId,
  onClose,
}: {
  clauseId: string | null
  onClose: () => void
}) {
  const clause = useClause(clauseId)
  return (
    <Modal title={CLAUSE_MODAL_TITLE} open={clauseId !== null} onClose={onClose}>
      {clause.isError ? (
        <ErrorNotice error={clause.error} onRetry={() => void clause.refetch()} />
      ) : !clause.data ? (
        <LoadingBlock />
      ) : (
        <div className="space-y-2 text-sm">
          <p className="flex flex-wrap items-center gap-2 font-semibold text-gray-900">
            <span>{clause.data.number}</span>
            <span>{clause.data.title}</span>
            {clause.data.synthetic && <SyntheticBadge />}
          </p>
          <p className="whitespace-pre-wrap text-gray-800">{clause.data.body}</p>
        </div>
      )}
    </Modal>
  )
}
