// 확인 질문 초안의 칸 (04-api 1.4). 빠진 정보 요약은 서버가 준 n·m을 그대로 적는다.

import type { QuestionDraft } from '@/api/types'
import { StaleNote } from '@/components/Feedback'
import { QUESTION_FIELD_LABEL_KEYS as L, missingSummaryLine } from './constants'
import { ClauseList, EditableText, LockedField, LockedGroup } from './fields'
import { useT } from '@/i18n'

export function QuestionFields({
  draft,
  value,
  onChange,
  disabled,
}: {
  draft: QuestionDraft
  value: (key: string) => string
  onChange: (key: string, value: string) => void
  disabled: boolean
}) {
  const t = useT()
  const { locked } = draft
  return (
    <div className="min-w-0 space-y-5">
      <div role="group" aria-label={t('draft.editableFieldsNote')} className="min-w-0 space-y-4">
        {draft.narrativeStale && <StaleNote />}
        <EditableText
          label={t(L.body)}
          value={value('body')}
          onChange={(v) => onChange('body', v)}
          disabled={disabled}
          multiline
          rows={6}
        />
      </div>
      <LockedGroup>
        <LockedField label={t(L.missingSummary)}>
          {locked.missingSummary.length === 0 ? (
            <p className="text-faint">{t('draft.noMissingInfo')}</p>
          ) : (
            <ul className="space-y-0.5">
              {locked.missingSummary.map((row) => (
                <li key={row.infoKey}>{missingSummaryLine(t, row.label, row.required, row.missing)}</li>
              ))}
            </ul>
          )}
        </LockedField>
        <LockedField label={t(L.clauses)} folded>
          <ClauseList clauses={locked.clauses} />
        </LockedField>
      </LockedGroup>
    </div>
  )
}
