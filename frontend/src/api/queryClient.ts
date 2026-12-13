import { QueryClient } from '@tanstack/react-query'
import { isApiError } from './client'

/** 조회 실패 때 다시 시도하는 횟수 */
const QUERY_RETRY_COUNT = 1

function shouldRetryQuery(failureCount: number, error: unknown): boolean {
  // 4xx는 다시 불러도 같은 결과이므로 재시도하지 않는다
  if (isApiError(error) && error.status >= 400 && error.status <= 499) {
    return false
  }
  return failureCount < QUERY_RETRY_COUNT
}

export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        retry: shouldRetryQuery,
        staleTime: 0,
        refetchOnWindowFocus: false,
      },
      mutations: { retry: 0 },
    },
  })
}
