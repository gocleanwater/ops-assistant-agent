// 초안 칸을 그리는 작은 부품. 고칠 수 있는 칸은 이름표가 붙은 입력란, 고정 칸은 회색 글자다.

import { useId, type ReactNode } from 'react'
import type { ClauseRef } from '@/api/types'
import { SyntheticBadge } from '@/components/Badge'
import { LOCKED_FIELDS_NOTE, NO_CLAUSES } from './constants'

const INPUT_CLASSES =
  'block w-full min-w-0 rounded border border-line-strong bg-bg px-2 py-1.5 text-sm leading-[1.5] text-ink focus:border-accent disabled:bg-field disabled:text-sub'

export function EditableText({
  label,
  value,
  onChange,
  disabled,
  multiline = false,
  rows = 4,
}: {
  label: string
  value: string
  onChange: (value: string) => void
  disabled?: boolean
  multiline?: boolean
  /** 여러 줄 칸의 줄 수(최소 3줄, 긴 본문·템플릿은 6줄) */
  rows?: number
}) {
  const id = useId()
  return (
    <div className="min-w-0 space-y-1">
      <label htmlFor={id} className="block text-xs leading-[1.4] text-sub">
        {label}
      </label>
      {multiline ? (
        <textarea
          id={id}
          rows={rows}
          value={value}
          disabled={disabled}
          onChange={(e) => onChange(e.target.value)}
          className={INPUT_CLASSES}
        />
      ) : (
        <input
          id={id}
          type="text"
          value={value}
          disabled={disabled}
          onChange={(e) => onChange(e.target.value)}
          className={INPUT_CLASSES}
        />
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
      <label htmlFor={id} className="block text-xs leading-[1.4] text-sub">
        {label}
      </label>
      <select
        id={id}
        value={value}
        disabled={disabled}
        onChange={(e) => onChange(e.target.value)}
        className={INPUT_CLASSES}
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

/** Spring이 채우는 칸 묶음. 회색 바탕에 "자동으로 채워지는 칸" 표시 */
export function LockedGroup({ children }: { children: ReactNode }) {
  return (
    <div
      role="group"
      aria-label={LOCKED_FIELDS_NOTE}
      className="min-w-0 space-y-3 rounded-md bg-field px-4 py-3 text-ink"
    >
      <p className="text-xs leading-[1.4] text-sub">{LOCKED_FIELDS_NOTE}</p>
      {children}
    </div>
  )
}

/** 고정 칸 하나: 이름표 + 내용 */
export function LockedField({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="min-w-0 space-y-1 break-words">
      <p className="text-xs leading-[1.4] text-sub">{label}</p>
      <div className="text-sm">{children}</div>
    </div>
  )
}

/** 근거 조항: 번호와 제목. 가상 조항이면 배지 */
export function ClauseList({ clauses }: { clauses: ClauseRef[] }) {
  if (clauses.length === 0) return <p className="text-sm text-faint">{NO_CLAUSES}</p>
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
