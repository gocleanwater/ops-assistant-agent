// 가운데: 준비 카드 (기능명세서 5.4). 항목은 서버 순서 그대로 그린다.

import { useState } from 'react'
import type { RegisteredPrepCard } from '@/api/types'
import { Badge, SyntheticBadge } from '@/components/Badge'
import { formatDateTime } from '@/lib/format'
import { prepCardStatusLabel } from '@/lib/labels'
import { ClauseModal } from '@/features/issue/ClauseModal'
import { ApproveAllButton } from './ApproveAllButton'
import { PrepItemBlock } from './PrepItemBlock'
import { CARD_STATUS_PREFIX, NO_ITEMS, basisAtText } from './text'

export function PrepCardView({
  card,
  packageId,
  selectedItemId,
  onSelectItem,
  refetching,
}: {
  card: RegisteredPrepCard
  packageId: string
  selectedItemId: string | null
  onSelectItem: (itemId: string) => void
  refetching: boolean
}) {
  const [clauseId, setClauseId] = useState<string | null>(null)
  return (
    <div className="min-w-0 space-y-3">
      <header className="min-w-0 space-y-2 rounded-lg border border-gray-200 bg-white p-3 break-words">
        <h2 className="text-base font-semibold text-gray-900">{card.updateLabel}</h2>
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="inline-flex items-center gap-1 text-xs text-gray-700">
            <span>{CARD_STATUS_PREFIX}</span>
            <Badge tone={card.status === 'READY' ? 'success' : 'neutral'}>
              {prepCardStatusLabel(card.status)}
            </Badge>
          </span>
          {card.synthetic && <SyntheticBadge />}
        </div>
        <p className="text-sm text-gray-700">{basisAtText(formatDateTime(card.basisAt))}</p>
        <ApproveAllButton card={card} packageId={packageId} refetching={refetching} />
      </header>
      {card.items.length === 0 ? (
        <p className="text-sm text-gray-500">{NO_ITEMS}</p>
      ) : (
        card.items.map((item) => (
          <PrepItemBlock
            key={item.id}
            item={item}
            packageId={packageId}
            updateId={card.updateId}
            selected={item.id === selectedItemId}
            onSelect={() => onSelectItem(item.id)}
            onOpenClause={setClauseId}
          />
        ))
      )}
      <ClauseModal clauseId={clauseId} onClose={() => setClauseId(null)} />
    </div>
  )
}
