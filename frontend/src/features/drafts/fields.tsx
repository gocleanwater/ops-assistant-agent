// 초안 칸을 그리는 작은 부품. 고칠 수 있는 칸은 이름표가 붙은 입력란, 고정 칸은 회색 글자다.

import { useId, type ReactNode } from 'react'
import type { ClauseRef } from '@/api/types'
import { SyntheticBadge } from '@/components/Badge'
import { LOCKED_FIELDS_NOTE, NO_CLAUSES } from './constants'

const INPUT_CLASSES =
  'block w-full min-w-0 rounded-md border border-gray-300 bg-white px-2 py-1.5 text-sm text-gray-900 disabled:bg-gray-100'

export function EditableText({
  label,
  value,
  onChange,
  disabled,
  multiline = false,
}: {
  label: string
  value: string
  onChange: (value: string) => void
  disabled?: boolean
  multiline?: boolean
}) {
  const id = useId()
  return (
    <div className="min-w-0 space-y-1">
      <label htmlFor={id} className="block text-xs font-medium text-gray-700">
        {label}
      </label>
      {multiline ? (
        <textarea
          id={id}
          rows={3}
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
      <label htmlFor={id} className="block text-xs font-medium text-gray-700">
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
      className="min-w-0 space-y-3 rounded-md border border-gray-200 bg-gray-100 p-2 text-gray-700"
    >
      <p className="text-xs font-medium text-gray-500">{LOCKED_FIELDS_NOTE}</p>
      {children}
    </div>
  )
}

/** 고정 칸 하나: 이름표 + 내용 */
export function LockedField({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="min-w-0 space-y-1 break-words">
      <p className="text-xs font-medium text-gray-600">{label}</p>
      <div className="text-sm">{children}</div>
    </div>
  )
}

/** 근거 조항: 번호와 제목. 가상 조항이면 배지 */
export function ClauseList({ clauses }: { clauses: ClauseRef[] }) {
  if (clauses.length === 0) return <p className="text-sm text-gray-500">{NO_CLAUSES}</p>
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
