import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { getVisitorId, VISITOR_ID_STORAGE_KEY } from './visitor'

const UUID_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

describe('getVisitorId', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('저장된 값이 없으면 새 UUID를 만들어 저장한다', () => {
    const id = getVisitorId()

    expect(id).toMatch(UUID_PATTERN)
    expect(localStorage.getItem(VISITOR_ID_STORAGE_KEY)).toBe(id)
  })

  it('저장된 UUID가 있으면 그대로 다시 쓴다', () => {
    const existing = '3f2b8c1e-5a4d-4e6f-9b7a-1c2d3e4f5a6b'
    localStorage.setItem(VISITOR_ID_STORAGE_KEY, existing)

    expect(getVisitorId()).toBe(existing)
    expect(getVisitorId()).toBe(existing)
  })

  it('형식이 틀린 값이면 새 UUID로 바꿔 저장한다', () => {
    localStorage.setItem(VISITOR_ID_STORAGE_KEY, 'not-a-uuid')

    const id = getVisitorId()

    expect(id).not.toBe('not-a-uuid')
    expect(id).toMatch(UUID_PATTERN)
    expect(localStorage.getItem(VISITOR_ID_STORAGE_KEY)).toBe(id)
  })

  describe('crypto.randomUUID가 없는 환경(보안 컨텍스트가 아닌 http)', () => {
    const V4_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/

    afterEach(() => {
      vi.unstubAllGlobals()
    })

    it('getRandomValues로 표준 형식의 v4 UUID를 만든다', () => {
      const real = globalThis.crypto
      vi.stubGlobal('crypto', {
        getRandomValues: (array: Uint8Array<ArrayBuffer>) => real.getRandomValues(array),
      })
      expect((globalThis.crypto as { randomUUID?: unknown }).randomUUID).toBeUndefined()

      const first = getVisitorId()
      expect(first).toMatch(V4_PATTERN)
      expect(localStorage.getItem(VISITOR_ID_STORAGE_KEY)).toBe(first)

      localStorage.clear()
      expect(getVisitorId()).not.toBe(first)
    })
  })
})
