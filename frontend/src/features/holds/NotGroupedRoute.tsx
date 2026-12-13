import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useNotGrouped } from '@/api/hooks'
import { PageRegion } from '@/app/panes'
import { Page } from '@/components/Page'
import { Callout } from '@/components/Callout'
import { useRetreatEmptyPage } from '@/lib/useRetreatEmptyPage'
import { HoldsTabs } from './HoldsTabs'
import { PostListPanel } from './PostListPanel'
import { useT } from '@/i18n'

/**
 * 묶지 않은 글 라우트. 보기 전용이라 "옮기기"가 없다.
 */
export function NotGroupedRoute() {
  const t = useT()
  const { packageId = '' } = useParams()
  const [page, setPage] = useState(0)
  const notGrouped = useNotGrouped(packageId, page)

  // 처음으로 되돌리기 등으로 마지막 쪽이 비면 앞 쪽으로 돌아간다
  useRetreatEmptyPage(page, setPage, notGrouped.data, notGrouped.isPlaceholderData)

  return (
    <Page title={t('holds.holdsTitle')}>
      <HoldsTabs packageId={packageId} current="notGrouped" />
      <PageRegion label={t('holds.notGroupedTitle')}>
        <PostListPanel
          description={t('holds.notGroupedNote')}
          emptyText={t('holds.notGroupedEmpty')}
          query={notGrouped}
          onPageChange={setPage}
        />
      </PageRegion>
      <PageRegion label={t('holds.notGroupedGuideRegion')} className="mt-6">
        <Callout>{t('holds.notGroupedGuide')}</Callout>
      </PageRegion>
    </Page>
  )
}
