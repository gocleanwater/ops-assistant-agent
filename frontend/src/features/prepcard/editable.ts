// 준비 카드 항목의 고칠 수 있는 칸을 다루는 순수 함수 (04-api 1.5)

import type { PrepCardItem, PrepCardItemEditable } from '@/api/types'

/** 입력란에서 쓰는 값. 예상 문의는 한 줄에 하나씩 쓴 글 하나로 다룬다 */
export type EditableKey = keyof PrepCardItemEditable

/** 아직 결정할 수 있는 항목(승인 대기, 반려됨). 이때 결정 구역에 고칠 수 있는 칸이 모두 입력란으로 나온다 */
export function canDecide(item: PrepCardItem): boolean {
  return item.status === 'PENDING' || item.status === 'REJECTED'
}

/** 사용자가 손댄 칸의 입력 글자. 손대지 않은 칸은 없다 */
export type ItemEdits = Partial<Record<EditableKey, string>>

/** 서버가 정한 결정 상태. 바뀌면 화면의 입력 상태를 새로 시작한다 */
export function decisionKeyOf(item: PrepCardItem): string {
  return `${item.status}|${item.approval?.decidedAt ?? ''}`
}

/**
 * 준비 카드 화면에 머무는 동안 항목마다 들고 있는 저장하지 않은 수정.
 * 결정 상태(decisionKey)가 바뀐 뒤의 옛 수정은 버린 것으로 본다.
 */
export type UnsavedEdits = Readonly<Record<string, { decisionKey: string; edits: ItemEdits }>>

const NO_EDITS: ItemEdits = {}

/** 그 항목의 지금 결정 상태에서 한 수정만 돌려준다 */
export function editsOf(unsaved: UnsavedEdits, item: PrepCardItem): ItemEdits {
  const stored = unsaved[item.id]
  return stored && stored.decisionKey === decisionKeyOf(item) ? stored.edits : NO_EDITS
}

/** 서버 값과 다르게 고친 글이 남아 있는, 아직 승인 대기인 항목들 */
export function itemsWithUnsavedEdits(items: readonly PrepCardItem[], unsaved: UnsavedEdits): PrepCardItem[] {
  return items.filter(
    (item) =>
      item.status === 'PENDING' &&
      Object.keys(changedEditable(item.editable, editsOf(unsaved, item))).length > 0,
  )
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
  edits: ItemEdits,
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
