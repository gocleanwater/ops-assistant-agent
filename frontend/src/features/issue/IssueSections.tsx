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
import { ClauseButton } from './ClauseButton'
import {
  STAT_PENDING,
  baseUpdateText,
  channelCountsText,
  missingButtonLabel,
  overlapsText,
  relatedItemText,
} from './text'
import { useT, type Translate } from '@/i18n'

function period(from: string, to: string): string {
  return `${formatShortDate(from)}~${formatShortDate(to)}`
}

function doneText(t: Translate, done: boolean | null): string {
  if (done === null) return t('common.noInfo')
  return done ? t('issue.doneText') : t('issue.notDoneText')
}

/**
 * 제목 아래 꼬리표 한 줄: 유형, 긴급도, 상태, 가상 글 포함, 글 없음.
 * 속성 이름을 새로 만들지 않고 예전 머리의 문구·순서를 그대로 둔다.
 */
export function IssueTags({ issue }: { issue: IssueDetailData }) {
  const t = useT()
  return (
    <div role="group" aria-label={t('issue.issuePropertiesLabel')} className="flex flex-wrap items-center gap-1.5">
      <TypeBadge type={issue.typeLabel} />
      <span className="inline-flex items-center gap-1 text-xs text-sub">
        <span>{t('issue.urgencyPrefix')}</span>
        <UrgencyBadge urgency={issue.urgency} />
      </span>
      <IssueStatusBadge status={issue.status} />
      {issue.hasSynthetic && <Badge tone="synthetic">{t('common.hasSyntheticNote')}</Badge>}
      {issue.empty && <Badge>{t('issue.emptyIssueNote')}</Badge>}
    </div>
  )
}

/**
 * 근거 기준 보기(한 칸 화면)의 머리: 제목(h2), 꼬리표, 기준 업데이트.
 * 탭 화면에서는 Page의 h1과 meta가 이 자리를 맡는다.
 */
export function IssueHeader({ issue }: { issue: IssueDetailData }) {
  const t = useT()
  return (
    <header className="min-w-0 space-y-3 border-b border-line pb-4">
      <h2 className="text-base leading-[1.4] font-semibold break-words text-ink">{issue.title}</h2>
      <IssueTags issue={issue} />
      <p className="break-words text-sm text-sub">{baseUpdateText(t, issue)}</p>
    </header>
  )
}

/**
 * 숫자 칸 줄: 묶인 글(글 목록 응답의 total), 실제 리뷰, 가상 문의(이슈의 channelCounts).
 * 묶인 글 total을 아직 받지 못했으면 값 자리에 줄표만 둔다.
 */
export function IssueStats({ issue, postsTotal }: { issue: IssueDetailData; postsTotal: number | undefined }) {
  const t = useT()
  return (
    <StatRow
      label={t('issue.statsLabel')}
      items={[
        { label: t('issue.statBoundPosts'), value: postsTotal ?? STAT_PENDING },
        { label: t('issue.statReviews'), value: issue.channelCounts.review },
        { label: t('issue.statInquiries'), value: issue.channelCounts.inquiry },
      ]}
    />
  )
}

export function SummarySection({ issue }: { issue: IssueDetailData }) {
  const t = useT()
  return (
    <Section title={t('issue.sectionSummary')}>
      {issue.origin === 'VISITOR' ? (
        <p className="text-sm text-faint">{t('issue.noInterpretation')}</p>
      ) : issue.summary === null ? (
        <p className="text-sm text-faint">{t('issue.noSummary')}</p>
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
  const t = useT()
  const { impact } = issue
  const related = impact.relatedChangeItem
  const showReason = issue.origin !== 'VISITOR' && !!impact.reason
  const hasFolded = impact.counts.length > 0 || impact.overlaps.length > 0 || showReason
  return (
    <Section title={t('issue.sectionImpact')}>
      <div className="space-y-4">
        <div className="space-y-1">
          <CountLines counts={impact.counts} showVersionUnknown />
          {impact.baseUpdate?.baseDateEstimated && (
            <p className="text-xs text-sub">{t('issue.estimatedCompareNote')}</p>
          )}
        </div>
        <div className="space-y-2">
          {issue.origin === 'VISITOR' ? (
            <p className="text-sm text-faint">{t('issue.noInterpretation')}</p>
          ) : (
            <>
              <div className="flex flex-wrap items-center gap-1.5 text-body text-ink">
                {related ? (
                  <>
                    <span className="break-words">{relatedItemText(t, related.title)}</span>
                    {related.synthetic && <SyntheticBadge />}
                  </>
                ) : (
                  <span className="text-faint">{t('issue.noRelatedItem')}</span>
                )}
                {impact.evidenceInsufficient && <Badge tone="warn">{t('issue.evidenceInsufficient')}</Badge>}
              </div>
              {impact.stale && <StaleNote />}
            </>
          )}
        </div>
        {hasFolded && (
          <Disclosure summary={t('issue.showPeriods')}>
            <div className="space-y-3">
              {impact.counts.length > 0 && (
                <ul aria-label={t('issue.periodsLabel')} className="space-y-0.5 text-xs text-sub">
                  {impact.counts.map((c) => (
                    <li key={c.market} className="break-words">
                      {t('issue.periodLine', {
                        market: c.market,
                        before: period(c.before.from, c.before.to),
                        after: period(c.after.from, c.after.to),
                      })}
                    </li>
                  ))}
                </ul>
              )}
              {impact.overlaps.length > 0 && (
                <p className="break-words text-sm text-sub">
                  {overlapsText(
                    t,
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
  const t = useT()
  return (
    <Section title={t('issue.sectionCounts')}>
      <p className="text-body text-ink tabular-nums">
        {channelCountsText(t, issue.channelCounts.review, issue.channelCounts.inquiry)}
      </p>
      <AffectedVersionsTable versions={issue.affectedVersions} />
    </Section>
  )
}

function AffectedVersionsTable({ versions }: { versions: IssueDetailData['affectedVersions'] }) {
  const t = useT()
  if (versions.length === 0) return null
  return (
    <table className="mt-3 w-full max-w-md table-fixed border-collapse text-left text-sm">
      <caption className="sr-only">{t('issue.affectedVersions')}</caption>
      <thead>
        <tr className="border-b border-line text-xs text-sub">
          <th scope="col" className="py-1.5 pr-2 font-medium">
            {t('issue.affectedVersions')}
          </th>
          <th scope="col" className="py-1.5 text-right font-medium">
            {t('issue.countColumn')}
          </th>
        </tr>
      </thead>
      <tbody>
        {versions.map((v, i) => (
          <tr key={`${v.version ?? 'unknown'}-${i}`} className="border-b border-line">
            <td className="break-words py-1.5 pr-2">{v.version ?? t('common.versionUnknown')}</td>
            <td className="py-1.5 text-right tabular-nums">{t('common.countUnit', { count: v.count })}</td>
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
  const t = useT()
  return (
    <Section title={t('issue.sectionMissing')} aside={issue.manualStale ? <StaleNote /> : undefined}>
      {issue.missingInfo.length === 0 ? (
        <p className="text-sm text-faint">{t('issue.noMissingInfo')}</p>
      ) : (
        <ul className="divide-y divide-line text-sm text-ink">
          {issue.missingInfo.map((row) => (
            <li key={row.infoKey} className="flex min-h-10 flex-wrap items-center gap-1.5 py-1.5 break-words">
              <span>{t('issue.missingPrefix', { label: row.label, required: row.required })}</span>
              <Button
                type="button"
                variant="link"
                size="sm"
                aria-label={missingButtonLabel(t, row.label, row.missing)}
                aria-pressed={missingKey === row.infoKey}
                onClick={() => onFilterMissing(row.infoKey)}
                className="tabular-nums"
              >
                {t('common.countUnit', { count: row.missing })}
              </Button>
              <span>{t('issue.missingSuffix')}</span>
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
  const t = useT()
  const fields: { key: string; filled: boolean; node: ReactNode }[] = [
    { key: 'owner', filled: action.owner !== null, node: t('issue.owner', { value: action.owner ?? t('common.noInfo') }) },
    { key: 'due', filled: action.due !== null, node: t('issue.due', { value: action.due ?? t('common.noInfo') }) },
    { key: 'done', filled: action.done !== null, node: t('issue.doneLine', { value: doneText(t, action.done) }) },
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
        <Disclosure summary={t('issue.showAssignment')}>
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
  const t = useT()
  return (
    <Section title={t('issue.sectionActions')} aside={issue.manualStale ? <StaleNote /> : undefined}>
      {issue.origin === 'VISITOR' ? (
        <p className="text-sm text-faint">{t('issue.noInterpretation')}</p>
      ) : issue.actions.length === 0 ? (
        <p className="text-sm text-faint">{t('issue.noActions')}</p>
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
