// 결정 요청을 만드는 데 쓰는 순수 함수 (04-api 1.4)

import type { Translate } from '@/i18n'
import { OTHER_REJECT_CODE } from './constants'

/** 반려를 확정할 수 없는 이유. 확정할 수 있으면 null */
export function rejectBlockReason(t: Translate, code: string, text: string): string | null {
  if (code === '') return t('draft.rejectReasonMissing')
  if (code === OTHER_REJECT_CODE && text.trim() === '') return t('draft.rejectTextMissing')
  return null
}

/** 사용자가 손댄 칸 중 서버 값과 다른 칸만 남긴다(승인 요청의 editable) */
export function changedFields(
  original: Record<string, unknown>,
  edits: Record<string, string>,
): Record<string, string> {
  const changed: Record<string, string> = {}
  for (const [key, value] of Object.entries(edits)) {
    // 서버 값이 null인 칸에 쳤다 지운(공백뿐인) 경우는 고치지 않은 것으로 본다
    if (original[key] === null && value.trim() === '') continue
    if (original[key] !== value) changed[key] = value
  }
  return changed
}
