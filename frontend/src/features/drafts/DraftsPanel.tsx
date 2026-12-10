// 오른쪽 단: 초안과 승인 (기능명세서 5.5, 04-api 1.4).
// 이슈는 useIssue로 가운데 단과 같은 캐시를 쓴다. 초안은 서버가 준 순서 그대로 그린다.

import { useIssue } from '@/api/hooks'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { NO_DRAFTS, NO_DRAFTS_VISITOR } from './constants'
import { DraftCard } from './DraftCard'

function EmptyNote({ children }: { children: string }) {
  return (
    <p className="rounded-lg border border-dashed border-gray-300 bg-white p-4 text-sm text-gray-500">
      {children}
    </p>
  )
}

export function DraftsPanel(props: { packageId: string; issueId: string }) {
  const { packageId, issueId } = props
  const issue = useIssue(issueId)

  if (!issue.data) {
    if (issue.isError) {
      return <ErrorNotice error={issue.error} onRetry={() => void issue.refetch()} />
    }
    return <LoadingBlock />
  }

  const { origin, drafts, channelCounts } = issue.data
  if (origin === 'VISITOR') return <EmptyNote>{NO_DRAFTS_VISITOR}</EmptyNote>
  if (drafts.length === 0) return <EmptyNote>{NO_DRAFTS}</EmptyNote>

  return (
    <div className="min-w-0 space-y-3">
      {drafts.map((draftRef) => (
        <DraftCard
          key={draftRef.id}
          draftRef={draftRef}
          packageId={packageId}
          issueId={issueId}
          currentChannelCounts={channelCounts}
        />
      ))}
    </div>
  )
}
