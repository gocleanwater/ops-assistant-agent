import { useTimeline } from '@/api/hooks'
import type { ChannelCounts } from '@/api/types'
import { holdsPath, notGroupedPath, ungroupedPath } from '@/app/paths'
import { Tabs, type TabItem } from '@/components/Tabs'
import { useT } from '@/i18n'

export type HoldsTabId = 'holds' | 'ungrouped' | 'notGrouped'

function TabLabel({ name, counts }: { name: string; counts?: ChannelCounts }) {
  const t = useT()
  return (
    <span className="inline-flex items-baseline gap-1.5">
      {name}
      {counts && <span className="text-xs font-normal text-sub tabular-nums">{t('common.channelCounts', { review: counts.review, inquiry: counts.inquiry })}</span>}
    </span>
  )
}

/**
 * 보류함 화면 위의 경로식 탭("보류" / "긴급 높음(묶이지 않음)" / "묶지 않은 글").
 * 탭 옆 건수는 타임라인 응답의 holdCounts, ungroupedHighCounts 그대로다.
 * 타임라인에 그 건수가 없으므로 탭 옆에 건수를 붙이지 않는다.
 */
export function HoldsTabs({ packageId, current }: { packageId: string; current: HoldsTabId }) {
  const t = useT()
  const timeline = useTimeline(packageId)
  const items: TabItem[] = [
    {
      id: 'holds',
      label: <TabLabel name={t('holdsTabs.holdsTab')} counts={timeline.data?.holdCounts} />,
      to: holdsPath(packageId),
    },
    {
      id: 'ungrouped',
      label: <TabLabel name={t('holdsTabs.ungroupedTab')} counts={timeline.data?.ungroupedHighCounts} />,
      to: ungroupedPath(packageId),
    },
    {
      id: 'notGrouped',
      label: <TabLabel name={t('holdsTabs.notGroupedTab')} />,
      to: notGroupedPath(packageId),
    },
  ]
  return (
    <div className="mb-6">
      <Tabs label={t('holdsTabs.holdsTabsLabel')} idBase="holds-tabs" value={current} items={items} />
    </div>
  )
}
