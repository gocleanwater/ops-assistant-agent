import { useRef, useState, type ReactNode } from 'react'
import { useIssue, useIssueSnapshot } from '@/api/hooks'
import type { Post } from '@/api/types'
import { Callout } from '@/components/Callout'
import { SectionLevelContext } from '@/components/sectionLevel'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { ClauseModal } from './ClauseModal'
import { IssuePosts } from './IssuePosts'
import {
  ActionsSection,
  CountsSection,
  ImpactSection,
  IssueHeader,
  MissingInfoSection,
  SummarySection,
} from './IssueSections'
import { isNotFound } from './issueErrors'
import { useMissingFilter } from './useMissingFilter'
import { useT } from '@/i18n'

/** 근거 기준 보기의 글 목록 쿼리 값 (04-api 1.3) */
const BASIS_AT = 'basis'

/** 없는 이슈(404) 안내 */
export function IssueNotFound({ message }: { message: string }) {
  const t = useT()
  return (
    <Callout tone="gray" role="alert" className="space-y-1">
      <p className="font-semibold text-ink">{t('issue.issueNotFound')}</p>
      <p className="break-words text-sub">{message}</p>
    </Callout>
  )
}

/**
 * 이슈 내용을 한 칸에 위아래로 모두 보여 준다(기능명세서 5.3의 1~7번).
 * 준비 카드의 근거 기준 보기(basis)에서 쓴다. 이슈 상세 화면은 IssueRoute가 탭으로 나눠 그린다.
 */
export function IssueDetail({
  packageId: _packageId,
  issueId,
  renderPostActions,
  basis = false,
}: {
  packageId: string
  issueId: string
  renderPostActions?: (post: Post) => ReactNode
  /**
   * true면 준비 카드의 근거 기준 보기다(04-api 1.3 snapshot, posts?at=basis).
   * 고정 데이터 기준이라 글 옮기기 같은 글 단위 동작(renderPostActions)은 그리지 않는다.
   */
  basis?: boolean
}) {
  // 훅은 조건부로 부를 수 없어 둘 다 부르고, 쓰지 않는 쪽은 빈 ID로 꺼 둔다(enabled: !!issueId)
  const current = useIssue(basis ? '' : issueId)
  const snapshot = useIssueSnapshot(basis ? issueId : '')
  const issue = basis ? snapshot : current
  const [clauseId, setClauseId] = useState<string | null>(null)
  const postsRef = useRef<HTMLDivElement>(null)
  const { missingKey, setMissing } = useMissingFilter()

  if (issue.isError) {
    if (isNotFound(issue.error)) return <IssueNotFound message={issue.error.message} />
    // 다시 불러오기만 실패했으면(data 있음) 아래에서 내용을 그대로 두고 안내만 덧붙인다
    if (!issue.data) return <ErrorNotice error={issue.error} onRetry={() => void issue.refetch()} />
  }
  if (!issue.data) return <LoadingBlock />
  const data = issue.data

  const filterMissing = (infoKey: string) => {
    setMissing(infoKey)
    // 목록 위치로 내려간다(화면 환경에 따라 없을 수 있어 확인 후 호출)
    postsRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
  }
  const missingLabel = data.missingInfo.find((m) => m.infoKey === missingKey)?.label ?? null

  // 이슈 제목(IssueHeader)이 h2라 그 아래 구역 이름은 h3로 둔다
  return (
    <SectionLevelContext.Provider value="h3">
      <div className="space-y-8">
        {issue.isError && <ErrorNotice error={issue.error} onRetry={() => void issue.refetch()} />}
        <IssueHeader issue={data} />
        <SummarySection issue={data} />
        <ImpactSection issue={data} />
        <CountsSection issue={data} />
        <MissingInfoSection
          issue={data}
          missingKey={missingKey}
          onFilterMissing={filterMissing}
          onOpenClause={setClauseId}
        />
        <ActionsSection issue={data} onOpenClause={setClauseId} />
        <IssuePosts
          issueId={issueId}
          missingInfoKey={missingKey}
          missingLabel={missingLabel}
          onClearFilter={() => setMissing(null)}
          renderPostActions={basis ? undefined : renderPostActions}
          sectionRef={postsRef}
          at={basis ? BASIS_AT : undefined}
        />
        <ClauseModal clauseId={clauseId} onClose={() => setClauseId(null)} />
      </div>
    </SectionLevelContext.Provider>
  )
}
