// 준비 카드 항목 한 개의 화면: 근거와 세 구역을 읽고, 아래에서 사전 확인 요청·답변 템플릿을 결정한다.

import { useState } from 'react'
import type { PrepCardItem } from '@/api/types'
import { PageRegion } from '@/app/panes'
import { ClauseModal } from '@/features/issue/ClauseModal'
import type { ItemEdits } from './editable'
import { PrepItemBlock } from './PrepItemBlock'
import { PrepItemDecision } from './PrepItemDecision'
import { useT } from '@/i18n'

export function PrepItemScreen({
  item,
  packageId,
  updateId,
  refetching,
  edits,
  onEditsChange,
}: {
  item: PrepCardItem
  packageId: string
  updateId: string
  refetching: boolean
  edits: ItemEdits
  onEditsChange: (edits: ItemEdits) => void
}) {
  const t = useT()
  const [clauseId, setClauseId] = useState<string | null>(null)
  return (
    <>
      <PageRegion label={t('prep.prepCardRegion')}>
        <PrepItemBlock item={item} packageId={packageId} updateId={updateId} onOpenClause={setClauseId} />
        <ClauseModal clauseId={clauseId} onClose={() => setClauseId(null)} />
      </PageRegion>
      <PageRegion label={t('prep.prepItemRegion')} className="mt-8 space-y-6 border-t border-line pt-8">
        <PrepItemDecision item={item} packageId={packageId} updateId={updateId} refetching={refetching}
          edits={edits}
          onEditsChange={onEditsChange}
        />
      </PageRegion>
    </>
  )
}
