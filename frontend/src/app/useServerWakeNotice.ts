import { useIsFetching, useIsMutating } from '@tanstack/react-query'
import { useEffect, useState } from 'react'

/** 요청이 이 시간(ms) 넘게 끝나지 않으면 "서버를 깨우는 중" 안내를 띄운다 (NFR-09) */
export const SLOW_FETCH_MS = 5000

/** 조회나 변경 요청이 끊기지 않고 SLOW_FETCH_MS 넘게 이어지면 true */
export function useServerWakeNotice(): boolean {
  const busy = useIsFetching() + useIsMutating() > 0
  const [slow, setSlow] = useState(false)
  useEffect(() => {
    if (!busy) return
    const timer = setTimeout(() => setSlow(true), SLOW_FETCH_MS)
    return () => {
      clearTimeout(timer)
      setSlow(false)
    }
  }, [busy])
  return slow
}
