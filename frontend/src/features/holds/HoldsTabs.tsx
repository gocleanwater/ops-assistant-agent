import { useTimeline } from '@/api/hooks'
import type { ChannelCounts } from '@/api/types'
import { holdsPath, ungroupedPath } from '@/app/paths'
import { Tabs } from '@/components/Tabs'

export const HOLDS_TABS_LABEL = '보류함 목록'
export const HOLDS_TAB = '보류'
export const UNGROUPED_TAB = '긴급 높음(묶이지 않음)'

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
 * 보류함 화면 위의 경로식 탭 두 개("보류" / "긴급 높음(묶이지 않음)").
 * 탭 옆 건수는 타임라인 응답의 holdCounts, ungroupedHighCounts 그대로다.
 */
export function HoldsTabs({ packageId, current }: { packageId: string; current: 'holds' | 'ungrouped' }) {
  const timeline = useTimeline(packageId)
  return (
    <div className="mb-6">
      <Tabs
        label={HOLDS_TABS_LABEL}
        idBase="holds-tabs"
        value={current}
        items={[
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
        ]}
      />
    </div>
  )
}
