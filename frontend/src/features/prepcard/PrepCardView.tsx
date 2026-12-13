// 준비 카드의 항목 목록 (기능명세서 5.4). 항목은 서버 순서 그대로 한 행씩 그린다.
// 행에는 변경 항목 이름, 근거 표시(근거 있음/"근거 없음"), 결정 상태만 둔다. 근거 없는 항목도 숨기지 않는다.
// 꼬리표는 주의가 필요한 "승인 대기"에만 쓴다. 근거 표시와 그 밖의 결정 상태는 작은 회색 글자다.

import type { RegisteredPrepCard } from '@/api/types'
import { DraftStatusBadge } from '@/components/Badge'
import { EmptyNote } from '@/components/Page'
import { ListRow, RowList } from '@/components/ListRow'
import { basisTypeLabel, draftStatusLabel } from '@/lib/labels'
import { itemPath } from './itemPath'
import { useT } from '@/i18n'

export function PrepCardView({ card, packageId }: { card: RegisteredPrepCard; packageId: string }) {
  const t = useT()
  if (card.items.length === 0) return <EmptyNote>{t('prep.noItems')}</EmptyNote>
  return (
    <RowList label={t('prep.itemListLabel')}>
      {card.items.map((item) => (
        <ListRow
          key={item.id}
          to={itemPath(packageId, card.updateId, item.id)}
          title={item.changeItem.title}
          badges={item.status === 'PENDING' ? <DraftStatusBadge status={item.status} /> : undefined}
          meta={
            <span className="flex flex-wrap items-center gap-x-3">
              <span>{basisTypeLabel(t, item.basisType)}</span>
              {item.status !== 'PENDING' && <span>{draftStatusLabel(t, item.status)}</span>}
            </span>
          }
        />
      ))}
    </RowList>
  )
}
