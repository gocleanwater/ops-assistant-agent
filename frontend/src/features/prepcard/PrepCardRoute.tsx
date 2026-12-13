// 준비 카드 라우트. ?item이 없으면 항목 목록, ?item=PCI-001이면 그 항목 하나의 화면.
// 첫 항목을 저절로 고르지 않는다. 주소의 ?item이 카드에 없는 항목이면 목록을 보인다.

import { useState } from 'react'
import { useParams, useSearchParams } from 'react-router-dom'
import { usePrepCard } from '@/api/hooks'
import type { RegisteredPrepCard } from '@/api/types'
import { PageRegion } from '@/app/panes'
import { prepCardPath, prepCardsPath } from '@/app/paths'
import { Badge, SyntheticBadge } from '@/components/Badge'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { Page } from '@/components/Page'
import { formatDateTime } from '@/lib/format'
import { prepCardStatusLabel } from '@/lib/labels'
import { ApproveAllButton } from './ApproveAllButton'
import { decisionKeyOf, editsOf, itemsWithUnsavedEdits, type UnsavedEdits } from './editable'
import { PrepCardView } from './PrepCardView'
import { PrepItemScreen } from './PrepItemScreen'
import { ITEM_PARAM, basisAtText } from './text'
import { useT } from '@/i18n'

function CardMeta({ card }: { card: RegisteredPrepCard }) {
  const t = useT()
  return (
    <>
      <span>{t('prep.cardStatusPrefix')}</span>
      <Badge tone={card.status === 'READY' ? 'blue' : 'gray'}>{prepCardStatusLabel(t, card.status)}</Badge>
      {card.synthetic && <SyntheticBadge />}
      <span className="tabular-nums">{basisAtText(t, formatDateTime(card.basisAt))}</span>
    </>
  )
}

export function PrepCardRoute() {
  const t = useT()
  const { packageId = '', updateId = '' } = useParams()
  const [searchParams] = useSearchParams()
  const query = usePrepCard(updateId)
  const card = query.data
  const refetching = query.isFetching
  const listBack = { to: prepCardsPath(packageId), label: t('prep.backToPrepCards') }

  // 항목에서 고친 글은 이 라우트가 들고 있다. 목록에 다녀와도 남고, 다른 업데이트의 카드로 가면 버린다.
  const [unsaved, setUnsaved] = useState<UnsavedEdits>({})
  const [unsavedUpdateId, setUnsavedUpdateId] = useState(updateId)
  if (unsavedUpdateId !== updateId) {
    setUnsavedUpdateId(updateId)
    setUnsaved({})
  }

  if (query.isError && !card) {
    return (
      <Page back={listBack}>
        <PageRegion label={t('prep.prepCardRegion')}>
          <ErrorNotice error={query.error} onRetry={() => void query.refetch()} />
        </PageRegion>
      </Page>
    )
  }
  if (!card) {
    return (
      <Page back={listBack}>
        <PageRegion label={t('prep.prepCardRegion')}>
          <LoadingBlock />
        </PageRegion>
      </Page>
    )
  }
  if (!card.registered) {
    // 등록은 준비 카드 목록의 버튼이 한다. 여기서는 등록 요청을 보내지 않는다.
    return (
      <Page back={listBack}>
        <PageRegion label={t('prep.prepCardRegion')}>
          <p className="text-sm break-words text-faint">{t('prep.notRegisteredNotice')}</p>
        </PageRegion>
      </Page>
    )
  }

  const wanted = searchParams.get(ITEM_PARAM)
  const selected = card.items.find((item) => item.id === wanted) ?? null

  if (selected) {
    return (
      <Page
        title={selected.changeItem.title}
        back={{ to: prepCardPath(packageId, updateId), label: t('prep.backToItemList') }}
        meta={<span>{card.updateLabel}</span>}
      >
        {/* 항목이 바뀌면 반려 사유 같은 화면 상태는 처음부터 다시 만든다. 고친 글은 위 unsaved에 남는다 */}
        <PrepItemScreen
          key={selected.id}
          item={selected}
          packageId={packageId}
          updateId={updateId}
          refetching={refetching}
          edits={editsOf(unsaved, selected)}
          onEditsChange={(edits) =>
            setUnsaved((prev) => ({
              ...prev,
              [selected.id]: { decisionKey: decisionKeyOf(selected), edits },
            }))
          }
        />
      </Page>
    )
  }

  return (
    <Page
      title={card.updateLabel}
      back={listBack}
      meta={<CardMeta card={card} />}
      actions={
        <ApproveAllButton
          card={card}
          packageId={packageId}
          refetching={refetching}
          unsavedTitles={itemsWithUnsavedEdits(card.items, unsaved).map((item) => item.changeItem.title)}
        />
      }
    >
      <PageRegion label={t('prep.prepCardRegion')}>
        <PrepCardView card={card} packageId={packageId} />
      </PageRegion>
    </Page>
  )
}
