// 라우트 표. 다음 단계는 여기서 각 라우트의 element만 실제 화면으로 바꿔 끼운다.
// 경로 상수와 경로 만드는 함수는 paths.ts에 있다(순환 참조를 피하려고 분리).

import { Navigate, Route, Routes } from 'react-router-dom'
import { useMeta } from '@/api/hooks'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { IssueRoute } from '@/features/issue/IssueRoute'
import { AppShell } from './AppShell'
import { SiteBanner } from './TopBar'
import {
  APP_PATTERN,
  BASIS_ISSUE_SEGMENT,
  HOLDS_SEGMENT,
  ISSUE_SEGMENT,
  PREP_CARD_SEGMENT,
  ROOT_PATH,
  UNGROUPED_SEGMENT,
  appPath,
} from './paths'
import {
  BasisIssuePlaceholder,
  HoldsPlaceholder,
  NoSelectionPlaceholder,
  PrepCardPlaceholder,
  UngroupedPlaceholder,
} from './placeholders'

/** "/" → meta의 첫 앱으로 이동. 기다리거나 실패한 화면에도 위쪽 안내 문구를 둔다(NFR-02) */
function RedirectToFirstApp() {
  const meta = useMeta()
  const first = meta.data?.apps[0]
  if (!meta.isError && first) return <Navigate to={appPath(first.packageId)} replace />
  return (
    <div className="min-h-screen bg-gray-50 text-gray-900">
      <SiteBanner />
      <div className="p-3">
        {meta.isError ? (
          <ErrorNotice error={meta.error} onRetry={() => void meta.refetch()} />
        ) : !meta.data ? (
          <LoadingBlock />
        ) : (
          <ErrorNotice error={null} />
        )}
      </div>
    </div>
  )
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path={ROOT_PATH} element={<RedirectToFirstApp />} />
      <Route path={APP_PATTERN} element={<AppShell />}>
        <Route index element={<NoSelectionPlaceholder />} />
        <Route path={ISSUE_SEGMENT} element={<IssueRoute />} />
        <Route path={HOLDS_SEGMENT} element={<HoldsPlaceholder />} />
        <Route path={UNGROUPED_SEGMENT} element={<UngroupedPlaceholder />} />
        <Route path={PREP_CARD_SEGMENT} element={<PrepCardPlaceholder />} />
        <Route path={BASIS_ISSUE_SEGMENT} element={<BasisIssuePlaceholder />} />
      </Route>
      <Route path="*" element={<Navigate to={ROOT_PATH} replace />} />
    </Routes>
  )
}
