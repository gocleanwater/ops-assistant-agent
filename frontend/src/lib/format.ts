// 날짜·건수 문구 만들기. 숫자는 서버가 준 값을 그대로 쓴다.

import type { Count } from '@/api/types'
import { verdictLabel } from './labels'

/** '2026-11-17' → '11-17' */
export function formatShortDate(date: string): string {
  return date.slice(5, 10)
}

const pad = (n: number) => String(n).padStart(2, '0')

/** ISO 시각 → 'YYYY-MM-DD HH:mm' (브라우저 현지 시각). 읽을 수 없으면 받은 값 그대로 */
export function formatDateTime(iso: string): string {
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return iso
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/** `JP 전 0/23 → 후 10/28 (버전 미상 1건) · 증가` */
export function formatCountLine(
  count: Count,
  opts: { showVersionUnknown?: boolean } = {},
): string {
  const unknownNote = (n: number) =>
    opts.showVersionUnknown && n >= 1 ? ` (버전 미상 ${n}건)` : ''
  const before = `${count.before.related}/${count.before.total}${unknownNote(count.before.versionUnknown)}`
  const after = `${count.after.related}/${count.after.total}${unknownNote(count.after.versionUnknown)}`
  return `${count.market} 전 ${before} → 후 ${after} · ${verdictLabel(count)}`
}
