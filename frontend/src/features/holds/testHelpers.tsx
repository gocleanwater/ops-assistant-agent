// 보류함·옮기기 테스트용: routes.tsx 없이 틀(왼쪽 메뉴)과 이슈 목록, 이슈 상세, 보류함 세 화면만 그린다.

import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { setApiForTest } from '@/api'
import type { ApiClient } from '@/api/client'
import { createMockApi } from '@/api/mock/mockApi'
import { AppShell } from '@/app/AppShell'
import {
  APP_PATTERN,
  HOLDS_SEGMENT,
  ISSUE_SEGMENT,
  NOT_GROUPED_SEGMENT,
  UNGROUPED_SEGMENT,
} from '@/app/paths'
import { IssueRoute } from '@/features/issue/IssueRoute'
import { IssueListRoute } from '@/features/timeline/IssueListRoute'
import { createMemoryStorage } from '@/test/renderApp'
import { HoldsRoute } from './HoldsRoute'
import { NotGroupedRoute } from './NotGroupedRoute'
import { UngroupedRoute } from './UngroupedRoute'

/** 가짜 서버는 UUID 형식의 방문자 ID만 받는다 */
const VISITOR_ID = '00000000-0000-4000-8000-000000000002'

export function renderHolds(
  path: string,
  override: (api: ApiClient) => ApiClient = (api) => api,
) {
  const storage = createMemoryStorage()
  const restore = setApiForTest(
    override(createMockApi({ latencyMs: 0, stepGapMs: 0, storage, getVisitorId: () => VISITOR_ID })),
  )
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const utils = render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path={APP_PATTERN} element={<AppShell />}>
            <Route index element={<IssueListRoute />} />
            <Route path={ISSUE_SEGMENT} element={<IssueRoute />} />
            <Route path={HOLDS_SEGMENT} element={<HoldsRoute />} />
            <Route path={UNGROUPED_SEGMENT} element={<UngroupedRoute />} />
            <Route path={NOT_GROUPED_SEGMENT} element={<NotGroupedRoute />} />
          </Route>
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return { ...utils, restore }
}
