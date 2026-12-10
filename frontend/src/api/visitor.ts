// 방문자 ID (04-api 0.1)
// 브라우저가 처음 만든 UUID를 localStorage에 두고 모든 요청의 X-Visitor-Id 헤더에 쓴다.

export const VISITOR_ID_STORAGE_KEY = 'ops-assistant.visitorId'
export const VISITOR_ID_HEADER = 'X-Visitor-Id'

const UUID_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

export function isValidVisitorId(value: string | null): value is string {
  return value !== null && UUID_PATTERN.test(value)
}

/** 저장된 방문자 ID를 돌려준다. 없거나 UUID 형식이 아니면 새로 만들어 저장한다. */
export function getVisitorId(): string {
  const stored = localStorage.getItem(VISITOR_ID_STORAGE_KEY)
  if (isValidVisitorId(stored)) {
    return stored
  }
  const created = crypto.randomUUID()
  localStorage.setItem(VISITOR_ID_STORAGE_KEY, created)
  return created
}