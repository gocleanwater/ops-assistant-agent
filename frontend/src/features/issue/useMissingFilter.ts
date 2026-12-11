import { useSearchParams } from 'react-router-dom'
import { MISSING_PARAM } from './text'

/**
 * 빠진 정보 필터(?missing=). 주소에 두어 새로 고침해도 남는다.
 * setMissing의 extra로 같은 번에 다른 쿼리(예: tab=posts)도 바꾼다. 기록을 쌓지 않는다(replace).
 */
export function useMissingFilter() {
  const [searchParams, setSearchParams] = useSearchParams()
  const missingKey = searchParams.get(MISSING_PARAM)
  const setMissing = (infoKey: string | null, extra: Record<string, string> = {}) => {
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        if (infoKey) next.set(MISSING_PARAM, infoKey)
        else next.delete(MISSING_PARAM)
        for (const [key, value] of Object.entries(extra)) next.set(key, value)
        return next
      },
      { replace: true },
    )
  }
  return { missingKey, setMissing }
}
