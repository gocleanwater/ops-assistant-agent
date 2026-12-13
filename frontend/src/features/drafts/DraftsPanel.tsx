// 이슈 상세의 초안 탭: 초안과 승인 (기능명세서 5.5, 04-api 1.4).
// 이슈는 useIssue로 이슈 상세와 같은 캐시를 쓴다. 초안은 서버가 준 순서 그대로 그린다.

import { useIssue } from '@/api/hooks'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { EmptyNote } from '@/components/Page'
import { DraftCard } from './DraftCard'
import { useT } from '@/i18n'

export function DraftsPanel(props: { packageId: string; issueId: string }) {
  const t = useT()
  const { packageId, issueId } = props
  const issue = useIssue(issueId)

  if (!issue.data) {
    if (issue.isError) {
      return <ErrorNotice error={issue.error} onRetry={() => void issue.refetch()} />
    }
    return <LoadingBlock />
  }

  const { origin, drafts, channelCounts } = issue.data
  if (origin === 'VISITOR') return <EmptyNote>{t('draft.noDraftsVisitor')}</EmptyNote>
  if (drafts.length === 0) return <EmptyNote>{t('draft.noDrafts')}</EmptyNote>

  return (
    <div className="min-w-0 divide-y divide-line">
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
