import { isApiError } from '@/api/client'

const NOT_FOUND_STATUS = 404

/** 없는 이슈(404)인지. 이슈 상세 탭 화면과 근거 기준 보기가 함께 쓴다 */
export function isNotFound(error: unknown): error is Error {
  return isApiError(error) && error.status === NOT_FOUND_STATUS
}
