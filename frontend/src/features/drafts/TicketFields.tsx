// 개발팀 티켓 초안의 아홉 칸 (FR-30, 04-api 1.4). 서버가 준 값과 순서를 그대로 보여 준다.

import type { TicketDraft } from '@/api/types'
import { SyntheticBadge } from '@/components/Badge'
import { CountLines } from '@/components/CountLines'
import { StaleNote } from '@/components/Feedback'
import { PostRow } from '@/components/PostRow'
import { ESTIMATED_DATE_NOTE, VERSION_UNKNOWN } from '@/lib/labels'
import {
  BASE_DATE_PREFIX,
  BASE_UPDATE_PREFIX,
  EDITABLE_FIELDS_NOTE,
  NO_AFFECTED_VERSIONS,
  NO_RELATED_CHANGE,
  NO_REPRESENTATIVE_POSTS,
  SEVERITY_OPTIONS,
  TICKET_FIELD_LABELS as L,
  affectedVersionLine,
} from './constants'
import { ClauseList, EditableSelect, EditableText, LockedField, LockedGroup } from './fields'

/** 받은 심각도가 세 값이 아니면 그 값도 선택지에 넣는다 */
function severityOptions(current: string) {
  if (SEVERITY_OPTIONS.some((option) => option.value === current)) return SEVERITY_OPTIONS
  return [...SEVERITY_OPTIONS, { value: current, label: current }]
}

export function TicketFields({
  draft,
  value,
  onChange,
  disabled,
}: {
  draft: TicketDraft
  value: (key: string) => string
  onChange: (key: string, value: string) => void
  disabled: boolean
}) {
  const { locked } = draft
  const stale = draft.narrativeStale ? <StaleNote /> : null
  return (
    <div className="min-w-0 space-y-4">
      <div role="group" aria-label={EDITABLE_FIELDS_NOTE} className="min-w-0 space-y-4">
        {stale}
        <EditableText
          label={L.title}
          value={value('title')}
          onChange={(v) => onChange('title', v)}
          disabled={disabled}
        />
        <EditableText
          label={L.symptom}
          value={value('symptom')}
          onChange={(v) => onChange('symptom', v)}
          disabled={disabled}
          multiline
          rows={5}
        />
        <EditableText
          label={L.reproHints}
          value={value('reproHints')}
          onChange={(v) => onChange('reproHints', v)}
          disabled={disabled}
          multiline
          rows={4}
        />
        <EditableSelect
          label={L.severity}
          value={value('severity')}
          options={severityOptions(value('severity'))}
          onChange={(v) => onChange('severity', v)}
          disabled={disabled}
        />
        {stale}
        <EditableText
          label={L.severityReason}
          value={value('severityReason')}
          onChange={(v) => onChange('severityReason', v)}
          disabled={disabled}
          multiline
          rows={3}
        />
      </div>

      <LockedGroup>
        <LockedField label={L.affectedVersions}>
          {locked.affectedVersions.length === 0 ? (
            <p className="text-faint">{NO_AFFECTED_VERSIONS}</p>
          ) : (
            <ul className="space-y-0.5">
              {locked.affectedVersions.map((row) => (
                <li key={row.version ?? VERSION_UNKNOWN}>
                  {affectedVersionLine(row.version ?? VERSION_UNKNOWN, row.count)}
                </li>
              ))}
            </ul>
          )}
        </LockedField>

        <LockedField label={L.beforeAfter}>
          <CountLines counts={locked.beforeAfter} showVersionUnknown />
          {locked.baseUpdate && (
            <p className="mt-1 text-xs text-sub">
              {BASE_UPDATE_PREFIX} {locked.baseUpdate.label} · {BASE_DATE_PREFIX}{' '}
              {locked.baseUpdate.baseDate}
              {locked.baseUpdate.baseDateEstimated && ` · ${ESTIMATED_DATE_NOTE}`}
            </p>
          )}
          {locked.baseDateNote && <p className="text-xs text-sub">{locked.baseDateNote}</p>}
        </LockedField>

        <LockedField label={L.representativePosts} folded>
          {locked.representativePosts.length === 0 ? (
            <p className="text-faint">{NO_REPRESENTATIVE_POSTS}</p>
          ) : (
            <div className="divide-y divide-line">
              {locked.representativePosts.map((post) => (
                <PostRow key={post.id} post={post} />
              ))}
            </div>
          )}
        </LockedField>

        <LockedField label={L.relatedChangeItem}>
          {locked.relatedChangeItem ? (
            <span className="flex flex-wrap items-center gap-1.5">
              <span>{locked.relatedChangeItem.title}</span>
              {locked.relatedChangeItem.synthetic && <SyntheticBadge />}
            </span>
          ) : (
            <p className="text-faint">{NO_RELATED_CHANGE}</p>
          )}
        </LockedField>

        <LockedField label={L.clauses} folded>
          <ClauseList clauses={locked.clauses} />
        </LockedField>
      </LockedGroup>
    </div>
  )
}
