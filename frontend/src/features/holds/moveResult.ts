import type { MoveResponse } from '@/api/types'
import type { Translate } from '@/i18n'

/** 옮긴 결과 한 줄과, 가 볼 이슈(없으면 null) */
export interface MoveResult {
  message: string
  issueId: string | null
}

export function movedToIssueText(t: Translate, title: string): string {
  return t('holds.movedToIssue', { title })
}

export function movedToNewIssueText(t: Translate, title: string): string {
  return t('holds.movedToNewIssue', { title })
}

export function resultFrom(message: string, response: MoveResponse): MoveResult {
  return { message, issueId: response.toIssueId }
}
