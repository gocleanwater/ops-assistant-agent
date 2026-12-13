import type { ReactNode } from 'react'
import { useParams } from 'react-router-dom'
import { Disclosure } from '@/components/Disclosure'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { RowList } from '@/components/ListRow'
import { Page, SectionLabel } from '@/components/Page'
import { IssueRow } from './IssueRow'
import { QuietUpdateRow, UpdateGroup } from './UpdateRow'
import { useTimeline } from './useTimeline'
import { useT } from '@/i18n'

/**
 * 이슈 목록 화면 (앱 첫 화면, 02-functional-spec 5.2의 타임라인).
 * 업데이트는 서버 순서 그대로다. 이슈가 있는 업데이트는 머리줄 아래 이슈 행으로,
 * 이슈가 없는 업데이트는 순서를 지킨 채 맨 아래 "이슈가 없는 업데이트" 접기 안에 한 줄씩 둔다.
 */
export function IssueListRoute() {
  const t = useT()
  const { packageId = '' } = useParams()
  const timeline = useTimeline(packageId)

  let body: ReactNode
  if (timeline.isPending) {
    body = <LoadingBlock />
  } else if (!timeline.data) {
    body = <ErrorNotice error={timeline.error} onRetry={() => void timeline.refetch()} />
  } else {
    const data = timeline.data
    // 서버 순서를 그대로 두고 두 묶음으로만 나눈다(다시 정렬하지 않는다)
    const withIssues = data.updates.filter((u) => u.issues.length > 0)
    const quiet = data.updates.filter((u) => u.issues.length === 0)
    body = (
      <div className="space-y-8">
        {/* 다시 불러오기가 실패해도 이미 보이던 내용은 그대로 두고 안내만 덧붙인다 */}
        {timeline.isError && (
          <ErrorNotice error={timeline.error} onRetry={() => void timeline.refetch()} />
        )}
        <section aria-label={t('issueListRoute.updatesLabel')} className="space-y-8">
          {withIssues.map((update) => (
            <UpdateGroup key={update.id} packageId={packageId} update={update} />
          ))}
        </section>

        {data.unboundIssues.length > 0 && (
          <section aria-label={t('issueListRoute.unboundIssuesLabel')} className="space-y-1">
            <SectionLabel className="px-3">{t('issueListRoute.unboundIssuesLabel')}</SectionLabel>
            <RowList>
              {data.unboundIssues.map((issue) => (
                <IssueRow key={issue.id} packageId={packageId} issue={issue} />
              ))}
            </RowList>
          </section>
        )}

        {quiet.length > 0 && (
          <Disclosure summary={t('issueListRoute.quietUpdatesLabel')} className="border-t border-line pt-3">
            <ul aria-label={t('issueListRoute.quietUpdatesLabel')} className="divide-y divide-line">
              {quiet.map((update) => (
                <QuietUpdateRow key={update.id} update={update} />
              ))}
            </ul>
          </Disclosure>
        )}
      </div>
    )
  }

  return <Page title={t('issueListRoute.issuesTitle')}>{body}</Page>
}
