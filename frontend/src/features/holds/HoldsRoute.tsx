import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useHolds } from '@/api/hooks'
import { PageRegion } from '@/app/panes'
import { Page } from '@/components/Page'
import { Callout } from '@/components/Callout'
import { useRetreatEmptyPage } from '@/lib/useRetreatEmptyPage'
import {
  HOLDS_DESCRIPTION,
  HOLDS_EMPTY,
  HOLDS_GUIDE_REGION,
  HOLDS_GUIDE,
  HOLDS_TITLE,
} from './constants'
import { HoldsTabs } from './HoldsTabs'
import { PostListPanel } from './PostListPanel'
import { useMoveFlow } from './useMoveFlow'

/** 보류함 라우트: 위에 보류함 탭, 그 아래 보류 글 목록과 "옮기기", 맨 아래 짧은 안내 */
export function HoldsRoute() {
  const { packageId = '' } = useParams()
  const [page, setPage] = useState(0)
  const holds = useHolds(packageId, page)
  const flow = useMoveFlow(packageId, true)

  // 마지막 쪽의 글을 다 옮겨 쪽이 비면 앞 쪽으로 돌아간다
  useRetreatEmptyPage(page, setPage, holds.data, holds.isPlaceholderData)

  return (
    <Page title={HOLDS_TITLE}>
      <HoldsTabs packageId={packageId} current="holds" />
      <PageRegion label={HOLDS_TITLE}>
        <PostListPanel
          description={HOLDS_DESCRIPTION}
          emptyText={HOLDS_EMPTY}
          query={holds}
          onPageChange={setPage}
          renderActions={flow.moveButton}
          notice={flow.notice}
        />
        {flow.dialog}
      </PageRegion>
      <PageRegion label={HOLDS_GUIDE_REGION} className="mt-6">
        <Callout>{HOLDS_GUIDE}</Callout>
      </PageRegion>
    </Page>
  )
}
