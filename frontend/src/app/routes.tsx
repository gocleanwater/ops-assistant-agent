// 라우트 표. 각 라우트의 element가 본문의 화면 하나를 그린다(틀은 AppShell).
// 경로 상수와 경로 만드는 함수는 paths.ts에 있다(순환 참조를 피하려고 분리).

import { Navigate, Route, Routes } from 'react-router-dom'
import { useMeta } from '@/api/hooks'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { HoldsRoute } from '@/features/holds/HoldsRoute'
import { NotGroupedRoute } from '@/features/holds/NotGroupedRoute'
import { UngroupedRoute } from '@/features/holds/UngroupedRoute'
import { IssueRoute } from '@/features/issue/IssueRoute'
import { BasisIssueRoute } from '@/features/prepcard/BasisIssueRoute'
import { PrepCardRoute } from '@/features/prepcard/PrepCardRoute'
import { ReplayRoute } from '@/features/replay/ReplayRoute'
import { IssueListRoute } from '@/features/timeline/IssueListRoute'
import { PrepCardsRoute } from '@/features/timeline/PrepCardsRoute'
import { AppShell } from './AppShell'
import {
  APP_PATTERN,
  BASIS_ISSUE_SEGMENT,
  HOLDS_SEGMENT,
  ISSUE_SEGMENT,
  NOT_GROUPED_SEGMENT,
  PREP_CARDS_SEGMENT,
  PREP_CARD_SEGMENT,
  REPLAY_SEGMENT,
  ROOT_PATH,
  UNGROUPED_SEGMENT,
  appPath,
} from './paths'
import { SiteBanner } from './SiteBanner'

/** "/" → meta의 첫 앱으로 이동. 기다리거나 실패한 화면에도 위쪽 안내 문구를 둔다(NFR-02) */
function RedirectToFirstApp() {
  const meta = useMeta()
  const first = meta.data?.apps[0]
  if (!meta.isError && first) return <Navigate to={appPath(first.packageId)} replace />
  return (
    <div className="min-h-screen bg-bg text-ink">
      <SiteBanner />
      <main className="mx-auto max-w-[880px] px-4 py-8">
        {meta.isError ? (
          <ErrorNotice error={meta.error} onRetry={() => void meta.refetch()} />
        ) : !meta.data ? (
          <LoadingBlock />
        ) : (
          <ErrorNotice error={null} />
        )}
      </main>
    </div>
  )
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path={ROOT_PATH} element={<RedirectToFirstApp />} />
      <Route path={APP_PATTERN} element={<AppShell />}>
        <Route index element={<IssueListRoute />} />
        <Route path={ISSUE_SEGMENT} element={<IssueRoute />} />
        <Route path={HOLDS_SEGMENT} element={<HoldsRoute />} />
        <Route path={UNGROUPED_SEGMENT} element={<UngroupedRoute />} />
        <Route path={NOT_GROUPED_SEGMENT} element={<NotGroupedRoute />} />
        <Route path={PREP_CARDS_SEGMENT} element={<PrepCardsRoute />} />
        <Route path={PREP_CARD_SEGMENT} element={<PrepCardRoute />} />
        <Route path={BASIS_ISSUE_SEGMENT} element={<BasisIssueRoute />} />
        <Route path={REPLAY_SEGMENT} element={<ReplayRoute />} />
      </Route>
      <Route path="*" element={<Navigate to={ROOT_PATH} replace />} />
    </Routes>
  )
}
