// 옮기기 창에서 고른 것과 요청 만들기 (순수 함수)

import type { MoveRequest } from '@/api/types'
import { MOVE_TARGET, NEW_ISSUE_TITLE_MAX } from './constants'

export type MoveChoice =
  | { kind: typeof MOVE_TARGET.ISSUE; issueId: string }
  | { kind: typeof MOVE_TARGET.NEW_ISSUE }
  | { kind: typeof MOVE_TARGET.OTHER }

/** 앞뒤 공백을 뗀 새 이슈 제목. 1~60자가 아니면 null */
export function validNewTitle(raw: string): string | null {
  const title = raw.trim()
  return title.length >= 1 && title.length <= NEW_ISSUE_TITLE_MAX ? title : null
}

/** 확정할 수 있으면 요청, 아니면 null */
export function buildMoveRequest(choice: MoveChoice | null, rawTitle: string): MoveRequest | null {
  if (!choice) return null
  if (choice.kind === MOVE_TARGET.ISSUE) {
    return { target: MOVE_TARGET.ISSUE, issueId: choice.issueId }
  }
  if (choice.kind === MOVE_TARGET.OTHER) return { target: MOVE_TARGET.OTHER }
  const title = validNewTitle(rawTitle)
  return title === null ? null : { target: MOVE_TARGET.NEW_ISSUE, title }
}
