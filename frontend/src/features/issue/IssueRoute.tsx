// 이슈 상세 화면 (DESIGN 7.2): 머리(뒤로 링크, 제목, 꼬리표) + 탭 네 개(개요 / 묶인 글 / 다음 할 일 / 초안).
// 탭 패널은 모두 그려 두고 안 고른 것만 숨긴다. 그래서 초안을 고치던 입력이 탭을 넘겨도 남는다.

import { useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useIssue, useIssuePosts } from '@/api/hooks'
import type { IssueDetail as IssueDetailData } from '@/api/types'
import { PageRegion } from '@/app/panes'
import { appPath } from '@/app/paths'
import { buttonClasses } from '@/components/buttonStyles'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { Page } from '@/components/Page'
import { TabPanel, Tabs } from '@/components/Tabs'
import { tabPanelId } from '@/components/tabIds'
import { useSearchTab } from '@/components/useSearchTab'
import { DraftsPanel } from '@/features/drafts/DraftsPanel'
import { useMoveFlow, type MoveFlow } from '@/features/holds/useMoveFlow'
import { ClauseModal } from './ClauseModal'
import { IssueNotFound } from './IssueDetail'
import { IssuePosts } from './IssuePosts'
import {
  ActionsSection,
  CountsSection,
  ImpactSection,
  IssueStats,
  IssueTags,
  MissingInfoSection,
  SummarySection,
} from './IssueSections'
import { isNotFound } from './issueErrors'
import {
  BACK_TO_ISSUES,
  DEFAULT_ISSUE_TAB,
  ISSUE_TAB_IDS,
  ISSUE_TAB_LABELS,
  ISSUE_TABS_ID,
  ISSUE_TABS_LABEL,
  POST_PAGE_SIZE,
  REVIEW_DRAFTS,
  baseUpdateText,
  type IssueTabId,
} from './text'
import { useMissingFilter } from './useMissingFilter'

/** 이슈 상세 화면 안 영역 이름(aria-label). 화면 낭독기와 테스트가 영역을 찾는 데 쓴다 */
const DETAIL_REGION = '이슈 상세'
const DRAFTS_REGION = '초안과 승인'
const POSTS_TAB: IssueTabId = 'posts'

export function IssueRoute() {
  const { packageId = '', issueId = '' } = useParams()
  // 이슈가 바뀌면 옮기기 창과 결과 문구, 조항 창도 새로 시작한다
  return <IssueScreen key={issueId} packageId={packageId} issueId={issueId} />
}

function IssueScreen({ packageId, issueId }: { packageId: string; issueId: string }) {
  const issue = useIssue(issueId)
  // 이슈 상세에서는 "그 외로 닫기"가 없다
  const flow = useMoveFlow(packageId, false)
  const back = { to: appPath(packageId), label: BACK_TO_ISSUES }

  let body
  if (!issue.data) {
    body = (
      <Page back={back}>
        {issue.isError ? (
          isNotFound(issue.error) ? (
            <IssueNotFound message={issue.error.message} />
          ) : (
            <ErrorNotice error={issue.error} onRetry={() => void issue.refetch()} />
          )
        ) : (
          <LoadingBlock />
        )}
      </Page>
    )
  } else {
    const data = issue.data
    body = (
      <Page
        back={back}
        title={data.title}
        meta={
          <div className="min-w-0 space-y-1.5">
            <IssueTags issue={data} />
            <p className="break-words text-sm text-sub">{baseUpdateText(data)}</p>
          </div>
        }
      >
        {/* 다시 불러오기만 실패했으면 받은 내용은 그대로 두고 안내만 덧붙인다 */}
        {issue.isError && (
          <div className="mb-6">
            <ErrorNotice error={issue.error} onRetry={() => void issue.refetch()} />
          </div>
        )}
        <IssueTabs packageId={packageId} issueId={issueId} issue={data} flow={flow} />
      </Page>
    )
  }

  return (
    <PageRegion label={DETAIL_REGION} className="">
      {body}
      {flow.dialog}
    </PageRegion>
  )
}

function IssueTabs({
  packageId,
  issueId,
  issue,
  flow,
}: {
  packageId: string
  issueId: string
  issue: IssueDetailData
  flow: MoveFlow
}) {
  const { current, toFor } = useSearchTab(ISSUE_TAB_IDS, DEFAULT_ISSUE_TAB)
  const { missingKey, setMissing } = useMissingFilter()
  const [clauseId, setClauseId] = useState<string | null>(null)
  // 개요의 "묶인 글" 숫자는 묶인 글 탭과 같은 첫 쪽 응답(같은 캐시)의 total이다
  const firstPage = useIssuePosts(issueId, { page: 0, size: POST_PAGE_SIZE })

  // 빠진 정보 숫자나 "초안 검토"를 누르면 다른 탭으로 넘어가며 누른 요소가 숨겨진다.
  // 초점이 사라지지 않게, 넘어간 뒤 그 탭 패널로 초점을 옮긴다.
  const focusTabRef = useRef<IssueTabId | null>(null)
  useEffect(() => {
    if (focusTabRef.current !== current) return
    focusTabRef.current = null
    document.getElementById(tabPanelId(ISSUE_TABS_ID, current))?.focus()
  }, [current, missingKey])

  const filterMissing = (infoKey: string) => {
    focusTabRef.current = POSTS_TAB
    setMissing(infoKey, { tab: POSTS_TAB })
  }
  const missingLabel = issue.missingInfo.find((m) => m.infoKey === missingKey)?.label ?? null

  return (
    <>
      <Tabs
        label={ISSUE_TABS_LABEL}
        idBase={ISSUE_TABS_ID}
        value={current}
        withPanels
        items={ISSUE_TAB_IDS.map((id) => ({ id, label: ISSUE_TAB_LABELS[id], to: toFor(id) }))}
      />

      <TabPanel idBase={ISSUE_TABS_ID} id="overview" selected={current === 'overview'} className="space-y-8">
        <div className="flex flex-wrap items-end justify-between gap-4">
          <IssueStats issue={issue} postsTotal={firstPage.data?.total} />
          <Link
            to={toFor('drafts')}
            replace
            onClick={() => {
              focusTabRef.current = 'drafts'
            }}
            className={buttonClasses('primary')}
          >
            {REVIEW_DRAFTS}
          </Link>
        </div>
        <SummarySection issue={issue} />
        <ImpactSection issue={issue} />
        <CountsSection issue={issue} />
      </TabPanel>

      <TabPanel idBase={ISSUE_TABS_ID} id="posts" selected={current === 'posts'} className="space-y-4">
        {flow.notice}
        <IssuePosts
          issueId={issueId}
          missingInfoKey={missingKey}
          missingLabel={missingLabel}
          onClearFilter={() => setMissing(null)}
          renderPostActions={flow.moveButton}
        />
      </TabPanel>

      <TabPanel idBase={ISSUE_TABS_ID} id="actions" selected={current === 'actions'} className="space-y-8">
        <MissingInfoSection
          issue={issue}
          missingKey={missingKey}
          onFilterMissing={filterMissing}
          onOpenClause={setClauseId}
        />
        <ActionsSection issue={issue} onOpenClause={setClauseId} />
      </TabPanel>

      <TabPanel idBase={ISSUE_TABS_ID} id="drafts" selected={current === 'drafts'}>
        <PageRegion label={DRAFTS_REGION} className="space-y-6">
          <DraftsPanel packageId={packageId} issueId={issueId} />
        </PageRegion>
      </TabPanel>

      <ClauseModal clauseId={clauseId} onClose={() => setClauseId(null)} />
    </>
  )
}
