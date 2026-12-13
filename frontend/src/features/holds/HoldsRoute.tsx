import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useHolds } from '@/api/hooks'
import { PageRegion } from '@/app/panes'
import { Page } from '@/components/Page'
import { Callout } from '@/components/Callout'
import { useRetreatEmptyPage } from '@/lib/useRetreatEmptyPage'
import { HoldsTabs } from './HoldsTabs'
import { PostListPanel } from './PostListPanel'
import { useMoveFlow } from './useMoveFlow'
import { useT } from '@/i18n'

/** 보류함 라우트: 위에 보류함 탭, 그 아래 보류 글 목록과 "옮기기", 맨 아래 짧은 안내 */
export function HoldsRoute() {
  const t = useT()
  const { packageId = '' } = useParams()
  const [page, setPage] = useState(0)
  const holds = useHolds(packageId, page)
  const flow = useMoveFlow(packageId, true)

  // 마지막 쪽의 글을 다 옮겨 쪽이 비면 앞 쪽으로 돌아간다
  useRetreatEmptyPage(page, setPage, holds.data, holds.isPlaceholderData)

  return (
    <Page title={t('holds.holdsTitle')}>
      <HoldsTabs packageId={packageId} current="holds" />
      <PageRegion label={t('holds.holdsTitle')}>
        <PostListPanel
          description={t('holds.holdsDescription')}
          emptyText={t('holds.holdsEmpty')}
          query={holds}
          onPageChange={setPage}
          renderActions={flow.moveButton}
          notice={flow.notice}
        />
        {flow.dialog}
      </PageRegion>
      <PageRegion label={t('holds.holdsGuideRegion')} className="mt-6">
        <Callout>{t('holds.holdsGuide')}</Callout>
      </PageRegion>
    </Page>
  )
}
