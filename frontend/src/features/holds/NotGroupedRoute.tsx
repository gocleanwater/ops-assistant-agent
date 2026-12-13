import { useState } from 'react'
import { Navigate, useParams } from 'react-router-dom'
import { supportsNotGrouped, useNotGrouped } from '@/api/hooks'
import { PageRegion } from '@/app/panes'
import { holdsPath } from '@/app/paths'
import { Page } from '@/components/Page'
import { Callout } from '@/components/Callout'
import { useRetreatEmptyPage } from '@/lib/useRetreatEmptyPage'
import { HoldsTabs } from './HoldsTabs'
import { PostListPanel } from './PostListPanel'
import { useT } from '@/i18n'

/**
 * 묶지 않은 글 라우트. 보기 전용이라 "옮기기"가 없다.
 * 계약에 없는 목록이라 가짜 응답 모드에서만 보인다. 실제 서버에서 쓰려면 04-api 변경이 먼저다.
 * 지금 API 구현이 이 목록을 주지 않으면 보류함으로 돌려보낸다.
 */
export function NotGroupedRoute() {
  const t = useT()
  const { packageId = '' } = useParams()
  const [page, setPage] = useState(0)
  const notGrouped = useNotGrouped(packageId, page)

  // 처음으로 되돌리기 등으로 마지막 쪽이 비면 앞 쪽으로 돌아간다
  useRetreatEmptyPage(page, setPage, notGrouped.data, notGrouped.isPlaceholderData)

  if (!supportsNotGrouped()) return <Navigate to={holdsPath(packageId)} replace />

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
