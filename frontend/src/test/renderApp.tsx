import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, render } from '@testing-library/react'
import { useEffect } from 'react'
import { MemoryRouter, useLocation } from 'react-router-dom'
import type { ApiClient, RunHandlers } from '@/api/client'
import { setApiForTest } from '@/api'
import { createMockApi, type MockApiOptions } from '@/api/mock/mockApi'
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

/** 주소가 바뀔 때마다 현재 경로와 쿼리를 테스트에 알려 주는 보이지 않는 도우미 */
function LocationProbe({ onLocation }: { onLocation: (pathname: string, search: string) => void }) {
  const location = useLocation()
  useEffect(() => {
    onLocation(location.pathname, location.search)
  }, [location, onLocation])
  return null
}

export interface RenderAppOptions {
  /** 주소(경로, 쿼리)가 바뀔 때마다 부른다 */
  onLocation?: (pathname: string, search: string) => void
  /** 가짜 서버의 저장소. 같은 storage로 다시 그리면 "새로 고침"과 같다 */
  storage?: Storage
  /** 방문자 ID. 없으면 가짜 api의 기본값(localStorage의 UUID) */
  getVisitorId?: () => string
  /** 가짜 api의 나머지 설정(예: 재생 단계 사이 간격 stepGapMs). 지연과 저장소는 위 값이 이긴다 */
  mockOptions?: Omit<MockApiOptions, 'latencyMs' | 'storage' | 'getVisitorId'>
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
        ...options.mockOptions,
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
        {options.onLocation && <LocationProbe onLocation={options.onLocation} />}
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return { ...utils, restore, queryClient, storage }
}

/**
 * 재생 스트림의 이벤트를 붙잡아 두었다가 테스트가 정한 만큼만 화면에 넘기는 문.
 * 가짜 서버는 그대로 진행하고(반영 시점도 그대로), 화면이 받는 시점만 늦춘다.
 * renderApp의 override에 gate.wrap을 넘겨 쓴다.
 */
export function createRunGate() {
  let holding = false
  const queue: (() => void)[] = []

  const deliver = (task: () => void) => {
    if (holding) queue.push(task)
    else task()
  }

  function wrapHandlers(handlers: RunHandlers): RunHandlers {
    return {
      onStarted: (event) => deliver(() => handlers.onStarted?.(event)),
      onStep: (event) => deliver(() => handlers.onStep?.(event)),
      onCompleted: (event) => deliver(() => handlers.onCompleted(event)),
      onFailed: (event) => deliver(() => handlers.onFailed(event)),
      onDisconnected: () => deliver(() => handlers.onDisconnected()),
    }
  }

  return {
    wrap(api: ApiClient): ApiClient {
      return {
        ...api,
        subscribeRun: (runId, handlers) => api.subscribeRun(runId, wrapHandlers(handlers)),
      }
    },
    /** 이후 이벤트를 붙잡는다 */
    hold() {
      holding = true
    },
    /** 붙잡아 둔 이벤트 수 */
    pending: () => queue.length,
    /** 붙잡은 이벤트를 앞에서부터 count개 화면에 넘긴다 */
    release(count: number) {
      act(() => {
        for (const task of queue.splice(0, count)) task()
      })
    },
    /** 붙잡은 이벤트를 모두 넘기고 더는 붙잡지 않는다 */
    releaseAll() {
      holding = false
      act(() => {
        for (const task of queue.splice(0)) task()
      })
    },
  }
}
