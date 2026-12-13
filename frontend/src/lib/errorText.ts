// 오류를 화면 문구로 바꾼다. 서버가 준 문구는 받은 그대로 보여 주고,
// 화면이 만든 실패(서버에 닿지 못함, 응답 형식을 모름)만 화면 언어의 문구로 보여 준다.

import { ApiError, NETWORK_ERROR_CODE, UNKNOWN_ERROR_CODE } from '@/api/client'
import type { Translate } from '@/i18n'

/** 서버 문구가 아니라 요청 계층이 만든 오류인지 */
export function isClientMadeError(error: ApiError): boolean {
  return error.code === NETWORK_ERROR_CODE || error.code === UNKNOWN_ERROR_CODE
}

/** ApiError가 아니거나 서버 문구가 비었으면 null. 부르는 쪽이 그 자리의 기본 문구를 쓴다 */
export function apiErrorText(t: Translate, error: unknown): string | null {
  if (!(error instanceof ApiError)) return null
  if (isClientMadeError(error)) return t('error.loadFailedMessage')
  return error.message || null
}
