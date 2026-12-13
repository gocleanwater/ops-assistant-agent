import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useUngrouped } from '@/api/hooks'
import { PageRegion } from '@/app/panes'
import { Page } from '@/components/Page'
import { Callout } from '@/components/Callout'
import { HoldsTabs } from './HoldsTabs'
import { PostListPanel } from './PostListPanel'
import { useT } from '@/i18n'

/** 긴급 높음(묶이지 않음) 라우트. 보기 전용이라 "옮기기"가 없다 */
export function UngroupedRoute() {
  const t = useT()
  const { packageId = '' } = useParams()
  const [page, setPage] = useState(0)
  const ungrouped = useUngrouped(packageId, page)
  return (
    <Page title={t('holds.holdsTitle')}>
      <HoldsTabs packageId={packageId} current="ungrouped" />
      <PageRegion label={t('holds.ungroupedTitle')}>
        <PostListPanel
          description={t('holds.ungroupedNote')}
          emptyText={t('holds.ungroupedEmpty')}
          query={ungrouped}
          onPageChange={setPage}
        />
      </PageRegion>
      <PageRegion label={t('holds.ungroupedGuideRegion')} className="mt-6">
        <Callout>{t('holds.ungroupedGuide')}</Callout>
      </PageRegion>
    </Page>
  )
}
