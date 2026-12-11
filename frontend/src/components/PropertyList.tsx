import type { ReactNode } from 'react'

/**
 * 속성 표 (DESIGN 6.4): 화면 제목 아래에 두는 "이름 | 값" 줄 목록.
 * 넓은 화면(sm 이상)에서는 이름 120px 회색 + 오른쪽 값, 좁은 화면에서는 이름 위 · 값 아래로 쌓인다.
 * dl/dt/dd로 그린다. PropertyRow는 PropertyList 안에서만 쓴다.
 */
export function PropertyList({ className = '', children }: { className?: string; children: ReactNode }) {
  return <dl className={`space-y-1 text-sm text-ink ${className}`}>{children}</dl>
}

export function PropertyRow({ label, children }: { label: ReactNode; children: ReactNode }) {
  return (
    <div className="flex flex-col gap-0.5 py-1 sm:flex-row sm:items-start sm:gap-3">
      <dt className="shrink-0 text-xs leading-[1.4] text-sub sm:w-[120px] sm:pt-0.5 sm:text-sm sm:leading-[1.5]">
        {label}
      </dt>
      <dd className="m-0 min-w-0 flex-1 break-words">{children}</dd>
    </div>
  )
}
