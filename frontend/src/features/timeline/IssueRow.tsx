import type { TimelineIssue } from '@/api/types'
import { issuePath } from '@/app/paths'
import { Badge, UrgencyBadge } from '@/components/Badge'
import { CountLines } from '@/components/CountLines'
import { ListRow } from '@/components/ListRow'
import { issueStatusLabel } from '@/lib/labels'
import { useT } from '@/i18n'

/**
 * 이슈 목록의 한 행. 행 전체가 이슈 링크이고 숫자는 서버가 준 그대로 그린다.
 * 꼬리표는 주의가 필요한 것(긴급 높음)과 규칙상 늘 보여야 하는 것(가상 글 포함)만 둔다.
 * 유형 꼬리표는 이슈 상세에서 본다. 상태(열림, 티켓 승인됨 등)는 꼬리표가 아니라 건수 줄 끝의 작은 글자다.
 * "증가" 판정은 건수 줄 안에서 굵은 빨강 글자다.
 */
export function IssueRow({ packageId, issue }: { packageId: string; issue: TimelineIssue }) {
  const t = useT()
  return (
    <ListRow
      to={issuePath(packageId, issue.id)}
      title={issue.title}
      badges={
        <>
          {issue.urgency === 'HIGH' && <UrgencyBadge urgency={issue.urgency} />}
          {issue.hasSynthetic && <Badge tone="synthetic">{t('common.hasSyntheticNote')}</Badge>}
        </>
      }
      meta={
        <div className="flex flex-wrap items-center gap-x-4 gap-y-0.5">
          <CountLines counts={issue.counts} layout="inline" />
          <span>{t('issueRow.inquiryCount', { count: issue.channelCounts.inquiry })}</span>
          {issue.empty && <span className="text-faint">{t('issueRow.emptyIssueNote')}</span>}
          <span>{issueStatusLabel(t, issue.status)}</span>
        </div>
      }
    />
  )
}
