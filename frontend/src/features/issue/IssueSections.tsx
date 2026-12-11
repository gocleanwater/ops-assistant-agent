// 이슈 상세의 구역들. 탭 화면(IssueRoute)과 근거 기준 보기(IssueDetail, 한 칸에 위아래로)가 함께 쓴다.
// 숫자는 서버가 준 값을 그대로 보여 주고 화면에서 다시 세지 않는다.

import type { ReactNode } from 'react'
import type { IssueAction, IssueDetail as IssueDetailData } from '@/api/types'
import {
  Badge,
  IssueStatusBadge,
  SyntheticBadge,
  TypeBadge,
  UrgencyBadge,
} from '@/components/Badge'
import { Button } from '@/components/Button'
import { CountLines } from '@/components/CountLines'
import { Disclosure } from '@/components/Disclosure'
import { StaleNote } from '@/components/Feedback'
import { Section } from '@/components/Section'
import { StatRow } from '@/components/StatRow'
import { formatShortDate } from '@/lib/format'
import { HAS_SYNTHETIC_NOTE, NO_INFO, VERSION_UNKNOWN } from '@/lib/labels'
import { ClauseButton } from './ClauseButton'
import {
  DONE_TEXT,
  EMPTY_ISSUE_NOTE,
  ESTIMATED_COMPARE_NOTE,
  EVIDENCE_INSUFFICIENT,
  ISSUE_PROPERTIES_LABEL,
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
  STATS_LABEL,
  STAT_BOUND_POSTS,
  STAT_INQUIRIES,
  STAT_PENDING,
  STAT_REVIEWS,
  URGENCY_PREFIX,
  baseUpdateText,
  channelCountsText,
  missingButtonLabel,
  missingInfoText,
  overlapsText,
  relatedItemText,
} from './text'

function period(from: string, to: string): string {
  return `${formatShortDate(from)}~${formatShortDate(to)}`
}

function doneText(done: boolean | null): string {
  if (done === null) return NO_INFO
  return done ? DONE_TEXT : NOT_DONE_TEXT
}

/**
 * 제목 아래 꼬리표 한 줄: 유형, 긴급도, 상태, 가상 글 포함, 글 없음.
 * 속성 이름을 새로 만들지 않고 예전 머리의 문구·순서를 그대로 둔다.
 */
export function IssueTags({ issue }: { issue: IssueDetailData }) {
  return (
    <div role="group" aria-label={ISSUE_PROPERTIES_LABEL} className="flex flex-wrap items-center gap-1.5">
      <TypeBadge type={issue.typeLabel} />
      <span className="inline-flex items-center gap-1 text-xs text-sub">
        <span>{URGENCY_PREFIX}</span>
        <UrgencyBadge urgency={issue.urgency} />
      </span>
      <IssueStatusBadge status={issue.status} />
      {issue.hasSynthetic && <Badge tone="synthetic">{HAS_SYNTHETIC_NOTE}</Badge>}
      {issue.empty && <Badge>{EMPTY_ISSUE_NOTE}</Badge>}
    </div>
  )
}

/**
 * 근거 기준 보기(한 칸 화면)의 머리: 제목(h2), 꼬리표, 기준 업데이트.
 * 탭 화면에서는 Page의 h1과 meta가 이 자리를 맡는다.
 */
export function IssueHeader({ issue }: { issue: IssueDetailData }) {
  return (
    <header className="min-w-0 space-y-3 border-b border-line pb-4">
      <h2 className="text-base leading-[1.4] font-semibold break-words text-ink">{issue.title}</h2>
      <IssueTags issue={issue} />
      <p className="break-words text-sm text-sub">{baseUpdateText(issue)}</p>
    </header>
  )
}

/**
 * 숫자 칸 줄: 묶인 글(글 목록 응답의 total), 실제 리뷰, 가상 문의(이슈의 channelCounts).
 * 묶인 글 total을 아직 받지 못했으면 값 자리에 줄표만 둔다.
 */
export function IssueStats({ issue, postsTotal }: { issue: IssueDetailData; postsTotal: number | undefined }) {
  return (
    <StatRow
      label={STATS_LABEL}
      items={[
        { label: STAT_BOUND_POSTS, value: postsTotal ?? STAT_PENDING },
        { label: STAT_REVIEWS, value: issue.channelCounts.review },
        { label: STAT_INQUIRIES, value: issue.channelCounts.inquiry },
      ]}
    />
  )
}

export function SummarySection({ issue }: { issue: IssueDetailData }) {
  return (
    <Section title={SECTION_SUMMARY}>
      {issue.origin === 'VISITOR' ? (
        <p className="text-sm text-faint">{NO_INTERPRETATION}</p>
      ) : issue.summary === null ? (
        <p className="text-sm text-faint">{NO_SUMMARY}</p>
      ) : (
        <div className="space-y-2">
          <p className="text-body break-words text-ink">{issue.summary}</p>
          {issue.summaryStale && <StaleNote />}
        </div>
      )}
    </Section>
  )
}

export function ImpactSection({ issue }: { issue: IssueDetailData }) {
  const { impact } = issue
  const related = impact.relatedChangeItem
  const showReason = issue.origin !== 'VISITOR' && !!impact.reason
  const hasFolded = impact.counts.length > 0 || impact.overlaps.length > 0 || showReason
  return (
    <Section title={SECTION_IMPACT}>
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
    </Section>
  )
}

/** 건수: 채널별 건수 한 줄과 영향받는 버전 표 */
export function CountsSection({ issue }: { issue: IssueDetailData }) {
  return (
    <Section title={SECTION_COUNTS}>
      <p className="text-body text-ink tabular-nums">
        {channelCountsText(issue.channelCounts.review, issue.channelCounts.inquiry)}
      </p>
      <AffectedVersionsTable versions={issue.affectedVersions} />
    </Section>
  )
}

function AffectedVersionsTable({ versions }: { versions: IssueDetailData['affectedVersions'] }) {
  if (versions.length === 0) return null
  return (
    <table className="mt-3 w-full max-w-md table-fixed border-collapse text-left text-sm">
      <caption className="sr-only">영향받는 버전</caption>
      <thead>
        <tr className="border-b border-line text-xs text-sub">
          <th scope="col" className="py-1.5 pr-2 font-medium">
            영향받는 버전
          </th>
          <th scope="col" className="py-1.5 text-right font-medium">
            건수
          </th>
        </tr>
      </thead>
      <tbody>
        {versions.map((v, i) => (
          <tr key={`${v.version ?? 'unknown'}-${i}`} className="border-b border-line">
            <td className="break-words py-1.5 pr-2">{v.version ?? VERSION_UNKNOWN}</td>
            <td className="py-1.5 text-right tabular-nums">{v.count}건</td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}

/** 빠진 정보: 줄마다 "n건 중 m건 미확인"의 m이 그 글만 보는 버튼이고, 오른쪽에 근거 조항 */
export function MissingInfoSection({
  issue,
  missingKey,
  onFilterMissing,
  onOpenClause,
}: {
  issue: IssueDetailData
  missingKey: string | null
  onFilterMissing: (infoKey: string) => void
  onOpenClause: (clauseId: string) => void
}) {
  return (
    <Section title={SECTION_MISSING} aside={issue.manualStale ? <StaleNote /> : undefined}>
      {issue.missingInfo.length === 0 ? (
        <p className="text-sm text-faint">{NO_MISSING_INFO}</p>
      ) : (
        <ul className="divide-y divide-line text-sm text-ink">
          {issue.missingInfo.map((row) => (
            <li key={row.infoKey} className="flex min-h-10 flex-wrap items-center gap-1.5 py-1.5 break-words">
              <span>{missingInfoText(row.label, row.required)}</span>
              <Button
                type="button"
                variant="link"
                size="sm"
                aria-label={missingButtonLabel(row.label, row.missing)}
                aria-pressed={missingKey === row.infoKey}
                onClick={() => onFilterMissing(row.infoKey)}
                className="tabular-nums"
              >
                {row.missing}건
              </Button>
              <span>{' 미확인'}</span>
              <span className="ml-auto">
                <ClauseButton clause={row.clause} onOpen={onOpenClause} />
              </span>
            </li>
          ))}
        </ul>
      )}
    </Section>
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

/** 다음 할 일: 항목 글, 근거 조항 번호, 담당·기한 */
export function ActionsSection({
  issue,
  onOpenClause,
}: {
  issue: IssueDetailData
  onOpenClause: (clauseId: string) => void
}) {
  return (
    <Section title={SECTION_ACTIONS} aside={issue.manualStale ? <StaleNote /> : undefined}>
      {issue.origin === 'VISITOR' ? (
        <p className="text-sm text-faint">{NO_INTERPRETATION}</p>
      ) : issue.actions.length === 0 ? (
        <p className="text-sm text-faint">{NO_ACTIONS}</p>
      ) : (
        <ul className="divide-y divide-line">
          {issue.actions.map((action: IssueAction, i) => (
            <li key={`${action.kind}-${i}`} className="space-y-1 py-3 text-body text-ink first:pt-1">
              <p className="break-words">{action.text}</p>
              <ClauseButton clause={action.clause} onOpen={onOpenClause} />
              <AssignmentLine action={action} />
            </li>
          ))}
        </ul>
      )}
    </Section>
  )
}
