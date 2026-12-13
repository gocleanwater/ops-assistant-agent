// API 구현 선택. 화면은 이 파일을 직접 쓰지 않고 `@/api/hooks`만 쓴다.
// VITE_API_BASE_URL이 있으면 실제 Spring 호출, 없으면 가짜 응답(데모·개발용)이다.

import type { ApiClient } from './client'
import { createHttpApi } from './http/httpApi'
import { createMockApi } from './mock/mockApi'

/** 개발 확인용: 가짜 모드에서만 읽는 주소 쿼리 이름 */
export const MOCK_RUN_FAULT_PARAM = 'mockRunFault'

const RUN_FAULTS = [
  'DISCONNECT_BEFORE_APPLY',
  'DISCONNECT_AFTER_APPLY',
  'RUN_FAILED',
] as const

type RunFault = (typeof RUN_FAULTS)[number]

function readRunFault(): RunFault | null {
  if (typeof window === 'undefined') return null
  const value = new URLSearchParams(window.location.search).get(
    MOCK_RUN_FAULT_PARAM,
  )
  return RUN_FAULTS.find((fault) => fault === value) ?? null
}

const rawBaseUrl = import.meta.env.VITE_API_BASE_URL
const baseUrl = typeof rawBaseUrl === 'string' ? rawBaseUrl.trim() : ''

export const isMockMode: boolean = baseUrl === ''

let current: ApiClient = isMockMode
  ? createMockApi({ runFault: readRunFault() })
  : createHttpApi(baseUrl)

/** 호출할 때마다 그 시점의 구현으로 넘기는 얇은 껍데기. 테스트에서 구현을 바꿔도 훅은 그대로다. */
export const api: ApiClient = new Proxy({} as ApiClient, {
  get(_target, property) {
    const value = Reflect.get(current, property)
    return typeof value === 'function' ? value.bind(current) : value
  },
})

/** 테스트에서 구현을 바꾼다. 돌려주는 함수를 부르면 원래대로 되돌린다. */
export function setApiForTest(client: ApiClient): () => void {
  const previous = current
  current = client
  return () => {
    current = previous
  }
}
