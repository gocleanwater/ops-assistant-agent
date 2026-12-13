import type { Count } from '@/api/types'
import { formatCountHead } from '@/lib/format'
import { verdictLabel } from '@/lib/labels'
import { useT } from '@/i18n'

/**
 * 마켓마다 한 줄씩 따로 그린다. counts가 비면 "기준 업데이트 없음".
 * 숫자는 줄을 맞추고(tabular-nums) 판정 글자만 굵게, "증가"만 위험색이다 (DESIGN 6.8).
 */
export function CountLines({
  counts,
  showVersionUnknown = false,
  layout = 'stack',
}: {
  counts: Count[]
  showVersionUnknown?: boolean
  /** stack: 마켓마다 한 줄(상세 화면). inline: 목록 행 안에서 옆으로 잇고 좁으면 줄을 바꾼다 */
  layout?: 'stack' | 'inline'
}) {
  const t = useT()
  const inline = layout === 'inline'
  if (counts.length === 0) {
    return <p className={`${inline ? 'text-xs' : 'text-sm'} text-faint`}>{t('common.noBaseUpdate')}</p>
  }
  return (
    <ul
      className={
        inline
          ? 'flex flex-wrap gap-x-4 gap-y-0.5 text-xs text-sub tabular-nums'
          : 'space-y-1 text-sm text-ink tabular-nums'
      }
    >
      {counts.map((count) => {
        // 판정 글자(줄 끝)만 굵게 한다.
        const head = formatCountHead(t, count, { showVersionUnknown })
        const verdict = verdictLabel(t, count)
        return (
          <li key={count.market} className="break-words">
            {head}
            <strong
              className={`font-semibold ${count.verdict === 'INCREASE' ? 'text-danger' : inline ? 'text-sub' : 'text-ink'}`}
            >
              {verdict}
            </strong>
          </li>
        )
      })}
    </ul>
  )
}
