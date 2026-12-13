import { supportsNotGrouped, useTimeline } from '@/api/hooks'
import type { ChannelCounts } from '@/api/types'
import { holdsPath, notGroupedPath, ungroupedPath } from '@/app/paths'
import { Tabs, type TabItem } from '@/components/Tabs'

export const HOLDS_TABS_LABEL = '보류함 목록'
export const HOLDS_TAB = '보류'
export const UNGROUPED_TAB = '긴급 높음(묶이지 않음)'
export const NOT_GROUPED_TAB = '묶지 않은 글'

export type HoldsTabId = 'holds' | 'ungrouped' | 'notGrouped'

const countsText = (counts: ChannelCounts) => `리뷰 ${counts.review} · 문의 ${counts.inquiry}`

function TabLabel({ name, counts }: { name: string; counts?: ChannelCounts }) {
  return (
    <span className="inline-flex items-baseline gap-1.5">
      {name}
      {counts && <span className="text-xs font-normal text-sub tabular-nums">{countsText(counts)}</span>}
    </span>
  )
}

/**
 * 보류함 화면 위의 경로식 탭("보류" / "긴급 높음(묶이지 않음)" / "묶지 않은 글").
 * 탭 옆 건수는 타임라인 응답의 holdCounts, ungroupedHighCounts 그대로다.
 * "묶지 않은 글"은 계약에 없는 목록이라 가짜 응답 모드에서만 보인다(실제 서버에서 쓰려면 04-api 변경이 먼저다).
 * 타임라인에 그 건수가 없으므로 탭 옆에 건수를 붙이지 않는다.
 */
export function HoldsTabs({ packageId, current }: { packageId: string; current: HoldsTabId }) {
  const timeline = useTimeline(packageId)
  const items: TabItem[] = [
    {
      id: 'holds',
      label: <TabLabel name={HOLDS_TAB} counts={timeline.data?.holdCounts} />,
      to: holdsPath(packageId),
    },
    {
      id: 'ungrouped',
      label: <TabLabel name={UNGROUPED_TAB} counts={timeline.data?.ungroupedHighCounts} />,
      to: ungroupedPath(packageId),
    },
  ]
  if (supportsNotGrouped()) {
    items.push({
      id: 'notGrouped',
      label: <TabLabel name={NOT_GROUPED_TAB} />,
      to: notGroupedPath(packageId),
    })
  }
  return (
    <div className="mb-6">
      <Tabs label={HOLDS_TABS_LABEL} idBase="holds-tabs" value={current} items={items} />
    </div>
  )
}
