import { useLocation, useSearchParams, type To } from 'react-router-dom'

/**
 * ?tab= 식 탭의 고른 값과 각 탭의 주소. 모르는 값이면 fallback이다.
 * toFor는 지금 경로와 다른 쿼리를 그대로 두고 tab만 바꾼다.
 */
export function useSearchTab<T extends string>(
  ids: readonly T[],
  fallback: T,
  param = 'tab',
): { current: T; toFor: (id: T) => To } {
  const [searchParams] = useSearchParams()
  const location = useLocation()
  const raw = searchParams.get(param)
  const current = (ids as readonly string[]).includes(raw ?? '') ? (raw as T) : fallback
  const toFor = (id: T): To => {
    const next = new URLSearchParams(searchParams)
    next.set(param, id)
    return { pathname: location.pathname, search: `?${next.toString()}` }
  }
  return { current, toFor }
}
