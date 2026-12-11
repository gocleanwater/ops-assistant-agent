import type { TimelineUpdate } from '@/api/types'
import { SyntheticBadge } from '@/components/Badge'
import { RowList } from '@/components/ListRow'
import { ESTIMATED_DATE_NOTE, updateStatusLabel } from '@/lib/labels'
import { IssueRow } from './IssueRow'

export const DATE_UNKNOWN_NOTE = '출시일 알 수 없음'

/** 기준일 · 추정 출시일 · 상태 한 줄. 기준일 칸이 이미 "출시일 알 수 없음"이면 같은 상태 이름은 되풀이하지 않는다 */
export function UpdateDateLine({ update }: { update: TimelineUpdate }) {
  return (
    <span className="text-xs text-sub tabular-nums">
      {update.baseDate ?? DATE_UNKNOWN_NOTE}
      {update.baseDateEstimated && <span> · {ESTIMATED_DATE_NOTE}</span>}
      {update.status !== 'DATE_UNKNOWN' && <span> · {updateStatusLabel(update.status)}</span>}
    </span>
  )
}

/** 업데이트 머리줄: 이름(14px 600) + 가상 데이터 꼬리표 + 기준일·상태 */
function UpdateHead({ update }: { update: TimelineUpdate }) {
  return (
    <div className="flex flex-wrap items-center gap-x-2 gap-y-1 px-3">
      <span className="text-sm font-semibold break-words text-ink">{update.label}</span>
      {update.synthetic && <SyntheticBadge />}
      <UpdateDateLine update={update} />
    </div>
  )
}

/** 이슈가 있는 업데이트: 머리줄 아래 이슈 행 */
export function UpdateGroup({ packageId, update }: { packageId: string; update: TimelineUpdate }) {
  return (
    <article aria-label={`업데이트 ${update.label}`} className="min-w-0 space-y-1">
      <UpdateHead update={update} />
      <RowList>
        {update.issues.map((issue) => (
          <IssueRow key={issue.id} packageId={packageId} issue={issue} />
        ))}
      </RowList>
    </article>
  )
}

/** 이슈가 없는 업데이트: 머리줄 한 줄만 */
export function QuietUpdateRow({ update }: { update: TimelineUpdate }) {
  return (
    <li>
      <article aria-label={`업데이트 ${update.label}`} className="flex min-h-10 items-center py-1.5">
        <UpdateHead update={update} />
      </article>
    </li>
  )
}
