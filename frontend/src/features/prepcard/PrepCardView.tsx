// 가운데: 준비 카드 (기능명세서 5.4). 항목은 서버 순서 그대로 그린다.

import { useState } from 'react'
import type { RegisteredPrepCard } from '@/api/types'
import { Badge, SyntheticBadge } from '@/components/Badge'
import { PropertyList, PropertyRow } from '@/components/PropertyList'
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
    <div className="min-w-0">
      <header className="min-w-0 space-y-3 border-b border-line pb-6 break-words">
        <h2 className="text-title font-bold text-ink max-xl:text-2xl">{card.updateLabel}</h2>
        {/* 읽는 순서: 카드 상태 → 근거 기준 시각 → 모두 승인. 버튼은 배치로만 오른쪽에 둔다 */}
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="min-w-0 flex-1 space-y-1">
            <PropertyList>
              <PropertyRow label={CARD_STATUS_PREFIX}>
                <span className="inline-flex flex-wrap items-center gap-1.5">
                  <Badge tone={card.status === 'READY' ? 'blue' : 'gray'}>
                    {prepCardStatusLabel(card.status)}
                  </Badge>
                  {card.synthetic && <SyntheticBadge />}
                </span>
              </PropertyRow>
            </PropertyList>
            <p className="py-1 text-sm text-sub">{basisAtText(formatDateTime(card.basisAt))}</p>
          </div>
          <ApproveAllButton card={card} packageId={packageId} refetching={refetching} />
        </div>
      </header>
      {card.items.length === 0 ? (
        <p className="pt-6 text-sm text-faint">{NO_ITEMS}</p>
      ) : (
        <div className="divide-y divide-line">
          {card.items.map((item) => (
            <PrepItemBlock
              key={item.id}
              item={item}
              packageId={packageId}
              updateId={card.updateId}
              selected={item.id === selectedItemId}
              onSelect={() => onSelectItem(item.id)}
              onOpenClause={setClauseId}
            />
          ))}
        </div>
      )}
      <ClauseModal clauseId={clauseId} onClose={() => setClauseId(null)} />
    </div>
  )
}
