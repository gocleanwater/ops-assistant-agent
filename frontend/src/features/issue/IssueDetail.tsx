import { useRef, useState, type ReactNode } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useIssue, useIssueSnapshot } from '@/api/hooks'
import { isApiError } from '@/api/client'
import type { IssueAction, IssueDetail as IssueDetailData, Post } from '@/api/types'
import {
  Badge,
  IssueStatusBadge,
  SyntheticBadge,
  TypeBadge,
  UrgencyBadge,
} from '@/components/Badge'
import { Button } from '@/components/Button'
import { Callout } from '@/components/Callout'
import { Disclosure } from '@/components/Disclosure'
import { CountLines } from '@/components/CountLines'
import { ErrorNotice, LoadingBlock, StaleNote } from '@/components/Feedback'
import { Section } from '@/components/Section'
import { formatShortDate } from '@/lib/format'
import {
  ESTIMATED_DATE_NOTE,
  HAS_SYNTHETIC_NOTE,
  NO_BASE_UPDATE,
  NO_INFO,
  VERSION_UNKNOWN,
} from '@/lib/labels'
import { ClauseButton } from './ClauseButton'
import { ClauseModal } from './ClauseModal'
import { IssuePosts } from './IssuePosts'
import {
  DONE_TEXT,
  ESTIMATED_COMPARE_NOTE,
  EVIDENCE_INSUFFICIENT,
  ISSUE_NOT_FOUND,
  MISSING_PARAM,
  NOT_DONE_TEXT,
  NO_ACTIONS,
  NO_INTERPRETATION,
  NO_MISSING_INFO,
  NO_RELATED_ITEM,
  NO_SUMMARY,
  SECTION_ACTIONS,
  SECTION_COUNTS,
  SECTION_IMPACT,
  SECTION_MISSING,
  SECTION_SUMMARY,
  URGENCY_PREFIX,
  channelCountsText,
  missingButtonLabel,
  missingInfoText,
  overlapsText,
  relatedItemText,
} from './text'

const NOT_FOUND_STATUS = 404
const EMPTY_ISSUE_NOTE = '글 없음'
/** 근거 기준 보기의 글 목록 쿼리 값 (04-api 1.3) */
const BASIS_AT = 'basis'

function period(from: string, to: string): string {
  return `${formatShortDate(from)}~${formatShortDate(to)}`
}

function doneText(done: boolean | null): string {
  if (done === null) return NO_INFO
  return done ? DONE_TEXT : NOT_DONE_TEXT
}

/** 이슈 상세 (기능명세서 5.3의 1~7번). 숫자는 서버가 준 값을 그대로 보여 준다. */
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
  const [searchParams, setSearchParams] = useSearchParams()
  const [clauseId, setClauseId] = useState<string | null>(null)
  const postsRef = useRef<HTMLDivElement>(null)
  const missingKey = searchParams.get(MISSING_PARAM)

  if (issue.isError) {
    if (isApiError(issue.error) && issue.error.status === NOT_FOUND_STATUS) {
      return (
        <Callout tone="gray" role="alert" className="space-y-1">
          <p className="font-semibold text-ink">{ISSUE_NOT_FOUND}</p>
          <p className="break-words text-sub">{issue.error.message}</p>
        </Callout>
      )
    }
    // 다시 불러오기만 실패했으면(data 있음) 아래에서 내용을 그대로 두고 안내만 덧붙인다
    if (!issue.data) return <ErrorNotice error={issue.error} onRetry={() => void issue.refetch()} />
  }
  if (!issue.data) return <LoadingBlock />
  const data = issue.data

  const filterMissing = (infoKey: string | null) => {
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        if (infoKey) next.set(MISSING_PARAM, infoKey)
        else next.delete(MISSING_PARAM)
        return next
      },
      { replace: true },
    )
    if (infoKey) {
      // 목록 위치로 내려간다(화면 환경에 따라 없을 수 있어 확인 후 호출)
      postsRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
    }
  }
  const missingLabel = data.missingInfo.find((m) => m.infoKey === missingKey)?.label ?? null

  return (
    <div className="space-y-8">
      {issue.isError && <ErrorNotice error={issue.error} onRetry={() => void issue.refetch()} />}
      <IssueHeader issue={data} />
      <Section title={SECTION_SUMMARY}>
        <SummaryBody issue={data} />
      </Section>
      <Section title={SECTION_IMPACT}>
        <ImpactBody issue={data} />
      </Section>
      <Section title={SECTION_COUNTS}>
        <p className="text-body text-ink">
          {channelCountsText(data.channelCounts.review, data.channelCounts.inquiry)}
        </p>
        <AffectedVersionsTable versions={data.affectedVersions} />
      </Section>
      <Section title={SECTION_MISSING} aside={data.manualStale ? <StaleNote /> : undefined}>
        {data.missingInfo.length === 0 ? (
          <p className="text-sm text-faint">{NO_MISSING_INFO}</p>
        ) : (
          <ul className="divide-y divide-line text-sm text-ink">
            {data.missingInfo.map((row) => (
              <li key={row.infoKey} className="flex flex-wrap items-center gap-1.5 py-2 break-words">
                <span>{missingInfoText(row.label, row.required)}</span>
                <Button
                  type="button"
                  variant="link"
                  size="sm"
                  aria-label={missingButtonLabel(row.label, row.missing)}
                  aria-pressed={missingKey === row.infoKey}
                  onClick={() => filterMissing(row.infoKey)}
                  className="tabular-nums"
                >
                  {row.missing}건
                </Button>
                <span>{' 미확인'}</span>
                <span className="ml-auto">
                  <ClauseButton clause={row.clause} onOpen={setClauseId} />
                </span>
              </li>
            ))}
          </ul>
        )}
      </Section>
      <Section title={SECTION_ACTIONS} aside={data.manualStale ? <StaleNote /> : undefined}>
        <ActionsBody issue={data} onOpenClause={setClauseId} />
      </Section>
      <IssuePosts
        issueId={issueId}
        missingInfoKey={missingKey}
        missingLabel={missingLabel}
        onClearFilter={() => filterMissing(null)}
        renderPostActions={basis ? undefined : renderPostActions}
        sectionRef={postsRef}
        at={basis ? BASIS_AT : undefined}
      />
      <ClauseModal clauseId={clauseId} onClose={() => setClauseId(null)} />
    </div>
  )
}

function IssueHeader({ issue }: { issue: IssueDetailData }) {
  const base = issue.impact.baseUpdate
  return (
    <header className="min-w-0 space-y-3 border-b border-line pb-4">
      <h2 className="text-title font-bold break-words text-ink max-xl:text-2xl">{issue.title}</h2>
      {/* 속성 이름을 새로 만들지 않고 예전 문구·순서 그대로 꼬리표 한 줄 + 기준 업데이트 한 줄로 둔다 */}
      <div className="flex flex-wrap items-center gap-1.5">
        <TypeBadge type={issue.typeLabel} />
        <span className="inline-flex items-center gap-1 text-xs text-sub">
          <span>{URGENCY_PREFIX}</span>
          <UrgencyBadge urgency={issue.urgency} />
        </span>
        <IssueStatusBadge status={issue.status} />
        {issue.hasSynthetic && <Badge tone="synthetic">{HAS_SYNTHETIC_NOTE}</Badge>}
        {issue.empty && <Badge>{EMPTY_ISSUE_NOTE}</Badge>}
      </div>
      <p className="break-words text-sm text-sub">
        {base
          ? `기준 업데이트: ${base.label} (기준일 ${formatShortDate(base.baseDate)}${
              base.baseDateEstimated ? ` · ${ESTIMATED_DATE_NOTE}` : ''
            })`
          : NO_BASE_UPDATE}
      </p>
    </header>
  )
}

function SummaryBody({ issue }: { issue: IssueDetailData }) {
  if (issue.origin === 'VISITOR') {
    return <p className="text-sm text-faint">{NO_INTERPRETATION}</p>
  }
  if (issue.summary === null) {
    return <p className="text-sm text-faint">{NO_SUMMARY}</p>
  }
  return (
    <div className="space-y-2">
      <p className="text-body break-words text-ink">{issue.summary}</p>
      {issue.summaryStale && <StaleNote />}
    </div>
  )
}

function ImpactBody({ issue }: { issue: IssueDetailData }) {
  const { impact } = issue
  const related = impact.relatedChangeItem
  const showReason = issue.origin !== 'VISITOR' && !!impact.reason
  const hasFolded = impact.counts.length > 0 || impact.overlaps.length > 0 || showReason
  return (
    <div className="space-y-4">
      <div className="space-y-1">
        <CountLines counts={impact.counts} showVersionUnknown />
        {impact.baseUpdate?.baseDateEstimated && (
          <p className="text-xs text-sub">{ESTIMATED_COMPARE_NOTE}</p>
        )}
      </div>
      <div className="space-y-2">
        {issue.origin === 'VISITOR' ? (
          <p className="text-sm text-faint">{NO_INTERPRETATION}</p>
        ) : (
          <>
            <div className="flex flex-wrap items-center gap-1.5 text-body text-ink">
              {related ? (
                <>
                  <span className="break-words">{relatedItemText(related.title)}</span>
                  {related.synthetic && <SyntheticBadge />}
                </>
              ) : (
                <span className="text-faint">{NO_RELATED_ITEM}</span>
              )}
              {impact.evidenceInsufficient && <Badge tone="warn">{EVIDENCE_INSUFFICIENT}</Badge>}
            </div>
            {impact.stale && <StaleNote />}
          </>
        )}
      </div>
      {hasFolded && (
        <Disclosure summary="기간과 이유 보기">
          <div className="space-y-3">
            {impact.counts.length > 0 && (
              <ul aria-label="비교 기간" className="space-y-0.5 text-xs text-sub">
                {impact.counts.map((c) => (
                  <li key={c.market} className="break-words">
                    {c.market} 기간: 전 {period(c.before.from, c.before.to)} · 후{' '}
                    {period(c.after.from, c.after.to)}
                  </li>
                ))}
              </ul>
            )}
            {impact.overlaps.length > 0 && (
              <p className="break-words text-sm text-sub">
                {overlapsText(
                  impact.overlaps.map((o) => ({
                    label: o.label,
                    shortDate: formatShortDate(o.baseDate),
                  })),
                )}
              </p>
            )}
            {showReason && <p className="text-body break-words text-sub">{impact.reason}</p>}
          </div>
        </Disclosure>
      )}
    </div>
  )
}

function AffectedVersionsTable({ versions }: { versions: IssueDetailData['affectedVersions'] }) {
  if (versions.length === 0) return null
  return (
    <table className="mt-2 w-full table-fixed border-collapse text-left text-sm">
      <caption className="sr-only">영향받는 버전</caption>
      <thead>
        <tr className="border-b border-line text-xs text-sub">
          <th scope="col" className="py-1 pr-2 font-medium">
            영향받는 버전
          </th>
          <th scope="col" className="py-1 text-right font-medium">
            건수
          </th>
        </tr>
      </thead>
      <tbody>
        {versions.map((v, i) => (
          <tr key={`${v.version ?? 'unknown'}-${i}`} className="border-b border-line">
            <td className="break-words py-1 pr-2">{v.version ?? VERSION_UNKNOWN}</td>
            <td className="py-1 text-right tabular-nums">{v.count}건</td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}

const ASSIGNMENT_LINE_CLASS = 'flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-sub'

/**
 * 담당·기한·완료 여부 (DESIGN 8.2). 실제 값이 있는 칸은 항목 아래 한 줄로 보이고,
 * 값이 없는 칸("확인된 정보 없음")은 "담당·기한 보기"로 접는다. 칸 순서는 담당 → 기한 → 완료 여부.
 */
function AssignmentLine({ action }: { action: IssueAction }) {
  const fields: { key: string; filled: boolean; node: ReactNode }[] = [
    { key: 'owner', filled: action.owner !== null, node: <>담당: {action.owner ?? NO_INFO}</> },
    { key: 'due', filled: action.due !== null, node: <>기한: {action.due ?? NO_INFO}</> },
    { key: 'done', filled: action.done !== null, node: <>완료 여부: {doneText(action.done)}</> },
  ]
  const filled = fields.filter((f) => f.filled)
  const empty = fields.filter((f) => !f.filled)
  return (
    <>
      {filled.length > 0 && (
        <div className={ASSIGNMENT_LINE_CLASS}>
          {filled.map((f) => (
            <span key={f.key}>{f.node}</span>
          ))}
        </div>
      )}
      {empty.length > 0 && (
        <Disclosure summary="담당·기한 보기">
          <div className={ASSIGNMENT_LINE_CLASS}>
            {empty.map((f) => (
              <span key={f.key}>{f.node}</span>
            ))}
          </div>
        </Disclosure>
      )}
    </>
  )
}

function ActionsBody({
  issue,
  onOpenClause,
}: {
  issue: IssueDetailData
  onOpenClause: (clauseId: string) => void
}) {
  if (issue.origin === 'VISITOR') {
    return <p className="text-sm text-faint">{NO_INTERPRETATION}</p>
  }
  if (issue.actions.length === 0) {
    return <p className="text-sm text-faint">{NO_ACTIONS}</p>
  }
  return (
    <ul className="divide-y divide-line">
      {issue.actions.map((action: IssueAction, i) => (
        <li key={`${action.kind}-${i}`} className="space-y-1 py-2 text-body text-ink">
          <p className="break-words">{action.text}</p>
          <ClauseButton clause={action.clause} onOpen={onOpenClause} />
          <AssignmentLine action={action} />
        </li>
      ))}
    </ul>
  )
}
