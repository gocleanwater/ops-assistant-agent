// 개발팀 티켓 초안의 아홉 칸 (FR-30, 04-api 1.4). 서버가 준 값과 순서를 그대로 보여 준다.

import type { TicketDraft } from '@/api/types'
import { SyntheticBadge } from '@/components/Badge'
import { CountLines } from '@/components/CountLines'
import { StaleNote } from '@/components/Feedback'
import { PostRow } from '@/components/PostRow'
import { SEVERITY_OPTIONS, TICKET_FIELD_LABEL_KEYS as L, affectedVersionLine } from './constants'
import { ClauseList, EditableSelect, EditableText, LockedField, LockedGroup } from './fields'
import { useT, type Translate } from '@/i18n'

/** 받은 심각도가 세 값이 아니면 그 값도 선택지에 넣는다 */
function severityOptions(t: Translate, current: string): { value: string; label: string }[] {
  const options = SEVERITY_OPTIONS.map((option) => ({ value: option.value, label: t(option.labelKey) }))
  if (options.some((option) => option.value === current)) return options
  return [...options, { value: current, label: current }]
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
  const t = useT()
  const { locked } = draft
  const stale = draft.narrativeStale ? <StaleNote /> : null
  return (
    <div className="min-w-0 space-y-5">
      <div role="group" aria-label={t('draft.editableFieldsNote')} className="min-w-0 space-y-4">
        {stale}
        <EditableText
          label={t(L.title)}
          value={value('title')}
          onChange={(v) => onChange('title', v)}
          disabled={disabled}
        />
        <EditableText
          label={t(L.symptom)}
          value={value('symptom')}
          onChange={(v) => onChange('symptom', v)}
          disabled={disabled}
          multiline
          rows={5}
        />
        <EditableText
          label={t(L.reproHints)}
          value={value('reproHints')}
          onChange={(v) => onChange('reproHints', v)}
          disabled={disabled}
          multiline
          rows={4}
        />
        <EditableSelect
          label={t(L.severity)}
          value={value('severity')}
          options={severityOptions(t, value('severity'))}
          onChange={(v) => onChange('severity', v)}
          disabled={disabled}
        />
        {stale}
        <EditableText
          label={t(L.severityReason)}
          value={value('severityReason')}
          onChange={(v) => onChange('severityReason', v)}
          disabled={disabled}
          multiline
          rows={3}
        />
      </div>

      <LockedGroup>
        <LockedField label={t(L.affectedVersions)}>
          {locked.affectedVersions.length === 0 ? (
            <p className="text-faint">{t('draft.noAffectedVersions')}</p>
          ) : (
            <ul className="space-y-0.5">
              {locked.affectedVersions.map((row) => (
                <li key={row.version ?? t('common.versionUnknown')}>
                  {affectedVersionLine(t, row.version ?? t('common.versionUnknown'), row.count)}
                </li>
              ))}
            </ul>
          )}
        </LockedField>

        <LockedField label={t(L.beforeAfter)}>
          <CountLines counts={locked.beforeAfter} showVersionUnknown />
          {locked.baseUpdate && (
            <p className="mt-1 text-xs text-sub">
              {t('draft.baseUpdatePrefix')} {locked.baseUpdate.label} · {t('draft.baseDatePrefix')}{' '}
              {locked.baseUpdate.baseDate}
              {locked.baseUpdate.baseDateEstimated && ` · ${t('common.estimatedDateNote')}`}
            </p>
          )}
          {locked.baseDateNote && <p className="text-xs text-sub">{locked.baseDateNote}</p>}
        </LockedField>

        <LockedField label={t(L.representativePosts)} folded>
          {locked.representativePosts.length === 0 ? (
            <p className="text-faint">{t('draft.noRepresentativePosts')}</p>
          ) : (
            <div className="divide-y divide-line">
              {locked.representativePosts.map((post) => (
                <PostRow key={post.id} post={post} />
              ))}
            </div>
          )}
        </LockedField>

        <LockedField label={t(L.relatedChangeItem)}>
          {locked.relatedChangeItem ? (
            <span className="flex flex-wrap items-center gap-1.5">
              <span>{locked.relatedChangeItem.title}</span>
              {locked.relatedChangeItem.synthetic && <SyntheticBadge />}
            </span>
          ) : (
            <p className="text-faint">{t('draft.noRelatedChange')}</p>
          )}
        </LockedField>

        <LockedField label={t(L.clauses)} folded>
          <ClauseList clauses={locked.clauses} />
        </LockedField>
      </LockedGroup>
    </div>
  )
}
