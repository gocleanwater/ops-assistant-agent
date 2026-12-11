import type { Count } from '@/api/types'
import { formatCountLine } from '@/lib/format'
import { NO_BASE_UPDATE, verdictLabel } from '@/lib/labels'

/**
 * 마켓마다 한 줄씩 따로 그린다. counts가 비면 "기준 업데이트 없음".
 * 숫자는 줄을 맞추고(tabular-nums) 판정 글자만 굵게, "증가"만 위험색이다 (DESIGN 6.4).
 */
export function CountLines({
  counts,
  showVersionUnknown = false,
}: {
  counts: Count[]
  showVersionUnknown?: boolean
}) {
  if (counts.length === 0) {
    return <p className="text-sm text-faint">{NO_BASE_UPDATE}</p>
  }
  return (
    <ul className="space-y-1 text-sm text-ink tabular-nums">
      {counts.map((count) => {
        const line = formatCountLine(count, { showVersionUnknown })
        const verdict = verdictLabel(count)
        // 판정 글자(줄 끝)만 굵게 한다.
        const head = line.slice(0, line.length - verdict.length)
        return (
          <li key={count.market} className="break-words">
            {head}
            <strong
              className={`font-semibold ${count.verdict === 'INCREASE' ? 'text-danger' : 'text-ink'}`}
            >
              {verdict}
            </strong>
          </li>
        )
      })}
    </ul>
  )
}
