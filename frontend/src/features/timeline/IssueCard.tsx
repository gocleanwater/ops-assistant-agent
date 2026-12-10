import { Link } from 'react-router-dom'
import type { TimelineIssue } from '@/api/types'
import { issuePath } from '@/app/paths'
import { Badge, IssueStatusBadge, TypeBadge, UrgencyBadge } from '@/components/Badge'
import { CountLines } from '@/components/CountLines'
import { HAS_SYNTHETIC_NOTE } from '@/lib/labels'

export const EMPTY_ISSUE_NOTE = '글 없음'

/** 타임라인의 이슈 카드. 카드 전체가 이슈 링크이고 숫자는 서버가 준 그대로 그린다. */
export function IssueCard({
  packageId,
  issue,
  selected,
}: {
  packageId: string
  issue: TimelineIssue
  selected: boolean
}) {
  return (
    <li>
      <Link
        to={issuePath(packageId, issue.id)}
        aria-current={selected ? 'page' : undefined}
        className={`block min-w-0 space-y-1 rounded-md border p-2 text-sm break-words hover:bg-gray-50 ${
          selected ? 'border-indigo-500 bg-indigo-50 ring-1 ring-indigo-500' : 'border-gray-200 bg-white'
        }`}
      >
        <span className="flex flex-wrap items-center gap-1">
          <TypeBadge type={issue.typeLabel} />
          <UrgencyBadge urgency={issue.urgency} />
          <span className="font-semibold text-gray-900">{issue.title}</span>
        </span>
        <CountLines counts={issue.counts} />
        <span className="block text-gray-700">문의 {issue.channelCounts.inquiry}건</span>
        <span className="flex flex-wrap items-center gap-1">
          <IssueStatusBadge status={issue.status} />
          {issue.hasSynthetic && <Badge tone="synthetic">{HAS_SYNTHETIC_NOTE}</Badge>}
          {issue.empty && <Badge>{EMPTY_ISSUE_NOTE}</Badge>}
        </span>
      </Link>
    </li>
  )
}
