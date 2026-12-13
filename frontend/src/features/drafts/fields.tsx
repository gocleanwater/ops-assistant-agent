// 초안 칸을 그리는 작은 부품. 고칠 수 있는 칸은 이름표가 붙은 입력란, 고정 칸은 회색 글자다.

import { useId, type ReactNode } from 'react'
import type { ClauseRef } from '@/api/types'
import { SyntheticBadge } from '@/components/Badge'
import { Disclosure } from '@/components/Disclosure'
import { FIELD_LABEL_CLASSES, INPUT_CLASSES } from './fieldStyles'
import { useT } from '@/i18n'

export function EditableText({
  label,
  value,
  onChange,
  disabled,
  multiline = false,
  rows = 4,
  lang,
  note,
}: {
  label: string
  value: string
  onChange: (value: string) => void
  disabled?: boolean
  multiline?: boolean
  /** 여러 줄 칸의 줄 수(최소 3줄, 긴 본문·템플릿은 6줄) */
  rows?: number
  /** 입력 글의 언어. 일본어 칸이면 'ja'를 줘서 한자가 일본어 글꼴로 그려지게 한다 */
  lang?: string
  /** 입력란 아래에 보이는 주의 안내(예: 번역 확인) */
  note?: string
}) {
  const id = useId()
  const noteId = useId()
  const describedBy = note ? noteId : undefined
  return (
    <div className="min-w-0 space-y-1">
      <label htmlFor={id} className={FIELD_LABEL_CLASSES}>
        {label}
      </label>
      {multiline ? (
        <textarea
          id={id}
          rows={rows}
          lang={lang}
          aria-describedby={describedBy}
          value={value}
          disabled={disabled}
          onChange={(e) => onChange(e.target.value)}
          className={INPUT_CLASSES}
        />
      ) : (
        <input
          id={id}
          type="text"
          lang={lang}
          aria-describedby={describedBy}
          value={value}
          disabled={disabled}
          onChange={(e) => onChange(e.target.value)}
          className={INPUT_CLASSES}
        />
      )}
      {note && (
        <p id={noteId} role="status" className="text-xs font-medium text-tag-orange-fg">
          {note}
        </p>
      )}
    </div>
  )
}

export function EditableSelect({
  label,
  value,
  options,
  onChange,
  disabled,
}: {
  label: string
  value: string
  options: readonly { value: string; label: string }[]
  onChange: (value: string) => void
  disabled?: boolean
}) {
  const id = useId()
  return (
    <div className="min-w-0 space-y-1">
      <label htmlFor={id} className={FIELD_LABEL_CLASSES}>
        {label}
      </label>
      <select
        id={id}
        value={value}
        disabled={disabled}
        onChange={(e) => onChange(e.target.value)}
        className={`${INPUT_CLASSES} sm:max-w-60`}
      >
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
    </div>
  )
}

/**
 * Spring이 채우는 칸 묶음. 회색 바탕에 "자동으로 채워지는 칸" 표시.
 * 묶음 전체를 접지 않는다: DESIGN 8.1의 "접지 않는 것"(영향 버전, 전후 건수와 판정, 빠진 정보 줄,
 * 관련 가능성 항목의 제목과 가상 꼬리표)이 들어 있기 때문이다. 참고용 칸만 `LockedField`의 `folded`로 접는다.
 */
export function LockedGroup({ children }: { children: ReactNode }) {
  const t = useT()
  return (
    <div
      role="group"
      aria-label={t('draft.lockedFieldsNote')}
      className="min-w-0 space-y-4 rounded-md bg-field px-4 py-4 text-ink"
    >
      <p className="text-[13px] leading-[1.4] font-medium text-sub">{t('draft.lockedFieldsNote')}</p>
      {children}
    </div>
  )
}

/** 고정 칸 하나: 이름표 + 내용. `folded`면 내용을 "{이름} 보기"로 접는다(DOM에는 그대로 있다) */
export function LockedField({
  label,
  children,
  folded = false,
}: {
  label: string
  children: ReactNode
  folded?: boolean
}) {
  const t = useT()
  return (
    <div className="min-w-0 space-y-1 break-words">
      <p className="text-xs leading-[1.4] font-medium text-sub">{label}</p>
      {folded ? (
        <Disclosure summary={t('draft.showField', { label })}>
          <div className="text-sm">{children}</div>
        </Disclosure>
      ) : (
        <div className="text-sm">{children}</div>
      )}
    </div>
  )
}

/** 근거 조항: 번호와 제목. 가상 조항이면 배지 */
export function ClauseList({ clauses }: { clauses: ClauseRef[] }) {
  const t = useT()
  if (clauses.length === 0) return <p className="text-sm text-faint">{t('draft.noClauses')}</p>
  return (
    <ul className="space-y-1">
      {clauses.map((clause) => (
        <li key={clause.id} className="flex flex-wrap items-center gap-1.5 break-words">
          <span>
            {clause.number} {clause.title}
          </span>
          {clause.synthetic && <SyntheticBadge />}
        </li>
      ))}
    </ul>
  )
}
