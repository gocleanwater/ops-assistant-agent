// 방문자 ID (04-api 0.1)
// 브라우저가 처음 만든 UUID를 localStorage에 두고 모든 요청의 X-Visitor-Id 헤더에 쓴다.

export const VISITOR_ID_STORAGE_KEY = 'ops-assistant.visitorId'
export const VISITOR_ID_HEADER = 'X-Visitor-Id'

const UUID_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

export function isValidVisitorId(value: string | null): value is string {
  return value !== null && UUID_PATTERN.test(value)
}

/**
 * 표준 형식(8-4-4-4-12)의 v4 UUID를 만든다.
 * crypto.randomUUID는 보안 컨텍스트(https, localhost)에만 있어서, 없으면 getRandomValues로 직접 만든다.
 */
function createUuid(): string {
  if (typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6] & 0x0f) | 0x40 // 버전 4
  bytes[8] = (bytes[8] & 0x3f) | 0x80 // RFC 4122 변형
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`
}

/** 저장된 방문자 ID를 돌려준다. 없거나 UUID 형식이 아니면 새로 만들어 저장한다. */
export function getVisitorId(): string {
  const stored = localStorage.getItem(VISITOR_ID_STORAGE_KEY)
  if (isValidVisitorId(stored)) {
    return stored
  }
  const created = createUuid()
  localStorage.setItem(VISITOR_ID_STORAGE_KEY, created)
  return created
}