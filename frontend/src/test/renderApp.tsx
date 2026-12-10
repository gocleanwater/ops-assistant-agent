import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import type { ApiClient } from '@/api/client'
import { setApiForTest } from '@/api'
import { createMockApi } from '@/api/mock/mockApi'
import App from '@/App'

export function createMemoryStorage(): Storage {
  const map = new Map<string, string>()
  return {
    get length() {
      return map.size
    },
    clear: () => map.clear(),
    getItem: (key: string) => map.get(key) ?? null,
    key: (index: number) => [...map.keys()][index] ?? null,
    removeItem: (key: string) => {
      map.delete(key)
    },
    setItem: (key: string, value: string) => {
      map.set(key, String(value))
    },
  } as Storage
}

export interface RenderAppOptions {
  /** 가짜 서버의 저장소. 같은 storage로 다시 그리면 "새로 고침"과 같다 */
  storage?: Storage
  /** 방문자 ID. 없으면 가짜 api의 기본값(localStorage의 UUID) */
  getVisitorId?: () => string
}

/**
 * 가짜 응답(지연 없음, 메모리 저장소)을 꽂고 앱을 그린다. 돌려주는 restore로 되돌린다.
 * 부를 때마다 새 QueryClient와 새 가짜 api를 만든다.
 */
export function renderApp(
  path: string,
  override: (api: ApiClient) => ApiClient = (api) => api,
  options: RenderAppOptions = {},
) {
  const storage = options.storage ?? createMemoryStorage()
  const restore = setApiForTest(
    override(
      createMockApi({
        latencyMs: 0,
        storage,
        ...(options.getVisitorId ? { getVisitorId: options.getVisitorId } : {}),
      }),
    ),
  )
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const utils = render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return { ...utils, restore, queryClient, storage }
}
