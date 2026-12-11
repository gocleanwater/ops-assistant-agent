// 준비 카드 항목의 고칠 수 있는 칸을 다루는 순수 함수 (04-api 1.5)

import type { PrepCardItem, PrepCardItemEditable } from '@/api/types'

/** 입력란에서 쓰는 값. 예상 문의는 한 줄에 하나씩 쓴 글 하나로 다룬다 */
export type EditableKey = keyof PrepCardItemEditable

/** 아직 결정할 수 있는 항목(승인 대기, 반려됨). 이때 결정 구역에 고칠 수 있는 칸이 모두 입력란으로 나온다 */
export function canDecide(item: PrepCardItem): boolean {
  return item.status === 'PENDING' || item.status === 'REJECTED'
}

const LINE_BREAK = /\r?\n/

/** 한 줄에 하나씩 쓴 글 → 줄 단위 배열. 앞뒤 공백을 지우고 빈 줄은 뺀다 */
export function linesToList(text: string): string[] {
  return text
    .split(LINE_BREAK)
    .map((line) => line.trim())
    .filter((line) => line !== '')
}

export function listToLines(list: readonly string[]): string {
  return list.join('\n')
}

/** 서버 값을 입력란 글자로 */
export function fieldText(editable: PrepCardItemEditable, key: EditableKey): string {
  const value = editable[key]
  return Array.isArray(value) ? listToLines(value) : value
}

function sameList(a: readonly string[], b: readonly string[]): boolean {
  return a.length === b.length && a.every((value, i) => value === b[i])
}

/**
 * 사용자가 손댄 칸 중 서버 값과 다른 칸만 남긴다(승인 요청의 editable).
 * 예상 문의는 줄 단위 배열로 바꿔 비교한다.
 */
export function changedEditable(
  original: PrepCardItemEditable,
  edits: Partial<Record<EditableKey, string>>,
): Partial<PrepCardItemEditable> {
  const changed: Partial<PrepCardItemEditable> = {}
  for (const [key, text] of Object.entries(edits) as [EditableKey, string | undefined][]) {
    if (text === undefined) continue
    if (key === 'expectedInquiries') {
      const list = linesToList(text)
      if (!sameList(list, original.expectedInquiries)) changed.expectedInquiries = list
    } else if (text !== original[key]) {
      changed[key] = text
    }
  }
  return changed
}
