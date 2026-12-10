// 준비 카드 라우트: 가운데에 카드, 오른쪽에 고른 항목의 사전 확인 요청·답변 템플릿과 결정.
// 고른 항목은 주소의 ?item=PCI-001로 둔다. 없거나 맞지 않으면 첫 항목이다.

import type { ReactNode } from 'react'
import { useParams, useSearchParams } from 'react-router-dom'
import { usePrepCard } from '@/api/hooks'
import { CenterPane, RightPane } from '@/app/panes'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { PrepCardView } from './PrepCardView'
import { PrepItemDecision } from './PrepItemDecision'
import {
  ITEM_PARAM,
  NOT_REGISTERED_NOTICE,
  NOT_REGISTERED_RIGHT,
  PREP_CARD_PANE,
  PREP_ITEM_PANE,
  SELECT_ITEM_HINT,
} from './text'

/** 세 단이 되는 최소 폭(AppShell과 같은 값). 이보다 좁으면 항목을 고를 때 오른쪽 단으로 내려간다 */
const WIDE_QUERY = '(min-width: 1280px)'

function Note({ children }: { children: ReactNode }) {
  return (
    <p className="rounded-lg border border-dashed border-gray-300 bg-white p-4 text-sm break-words text-gray-600">
      {children}
    </p>
  )
}

function scrollToRightPane() {
  const wide = typeof window.matchMedia === 'function' && window.matchMedia(WIDE_QUERY).matches
  if (wide) return
  document
    .querySelector('[data-pane="right"]')
    ?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
}

export function PrepCardRoute() {
  const { packageId = '', updateId = '' } = useParams()
  const [searchParams, setSearchParams] = useSearchParams()
  const query = usePrepCard(updateId)
  const card = query.data
  const refetching = query.isFetching

  const registered = card?.registered === true ? card : null
  const wanted = searchParams.get(ITEM_PARAM)
  const selected =
    registered?.items.find((item) => item.id === wanted) ?? registered?.items[0] ?? null

  const selectItem = (itemId: string) => {
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        next.set(ITEM_PARAM, itemId)
        return next
      },
      { replace: true },
    )
    scrollToRightPane()
  }

  let center: ReactNode
  let right: ReactNode
  if (query.isError && !card) {
    center = <ErrorNotice error={query.error} onRetry={() => void query.refetch()} />
    right = null
  } else if (!card) {
    center = <LoadingBlock />
    right = null
  } else if (!registered) {
    // 등록은 타임라인의 버튼이 한다. 여기서는 등록 요청을 보내지 않는다.
    center = <Note>{NOT_REGISTERED_NOTICE}</Note>
    right = <Note>{NOT_REGISTERED_RIGHT}</Note>
  } else {
    center = (
      <PrepCardView
        card={registered}
        packageId={packageId}
        selectedItemId={selected?.id ?? null}
        onSelectItem={selectItem}
        refetching={refetching}
      />
    )
    right = selected ? (
      // 항목이 바뀌면 입력 상태를 처음부터 다시 만든다
      <PrepItemDecision
        key={selected.id}
        item={selected}
        packageId={packageId}
        updateId={updateId}
        refetching={refetching}
      />
    ) : (
      <Note>{SELECT_ITEM_HINT}</Note>
    )
  }

  return (
    <>
      <CenterPane label={PREP_CARD_PANE}>{center}</CenterPane>
      <RightPane label={PREP_ITEM_PANE}>{right}</RightPane>
    </>
  )
}
