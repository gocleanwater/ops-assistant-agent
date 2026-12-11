import type { MoveResponse } from '@/api/types'

/** 옮긴 결과 한 줄과, 가 볼 이슈(없으면 null) */
export interface MoveResult {
  message: string
  issueId: string | null
}

export function movedToIssueText(title: string): string {
  return `'${title}' 이슈로 옮겼습니다`
}

export function movedToNewIssueText(title: string): string {
  return `새 이슈 '${title}'을(를) 만들어 옮겼습니다`
}

export const CLOSED_AS_OTHER_TEXT = '그 외로 닫았습니다'

export function resultFrom(message: string, response: MoveResponse): MoveResult {
  return { message, issueId: response.toIssueId }
}
