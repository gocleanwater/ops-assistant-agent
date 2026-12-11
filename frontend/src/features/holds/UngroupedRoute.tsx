import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useUngrouped } from '@/api/hooks'
import { PageRegion } from '@/app/panes'
import { Page } from '@/components/Page'
import { Callout } from '@/components/Callout'
import {
  HOLDS_TITLE,
  UNGROUPED_EMPTY,
  UNGROUPED_NOTE,
  UNGROUPED_GUIDE_REGION,
  UNGROUPED_GUIDE,
  UNGROUPED_TITLE,
} from './constants'
import { HoldsTabs } from './HoldsTabs'
import { PostListPanel } from './PostListPanel'

/** 긴급 높음(묶이지 않음) 라우트. 보기 전용이라 "옮기기"가 없다 */
export function UngroupedRoute() {
  const { packageId = '' } = useParams()
  const [page, setPage] = useState(0)
  const ungrouped = useUngrouped(packageId, page)
  return (
    <Page title={HOLDS_TITLE}>
      <HoldsTabs packageId={packageId} current="ungrouped" />
      <PageRegion label={UNGROUPED_TITLE}>
        <PostListPanel
          description={UNGROUPED_NOTE}
          emptyText={UNGROUPED_EMPTY}
          query={ungrouped}
          onPageChange={setPage}
        />
      </PageRegion>
      <PageRegion label={UNGROUPED_GUIDE_REGION} className="mt-6">
        <Callout>{UNGROUPED_GUIDE}</Callout>
      </PageRegion>
    </Page>
  )
}
