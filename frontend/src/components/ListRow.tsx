import type { ReactNode } from 'react'
import { Link, type To } from 'react-router-dom'

/**
 * 목록 (DESIGN 6장 행). 행 사이는 가는 선 하나. label이 있으면 그 이름의 목록이 된다.
 */
export function RowList({
  label,
  children,
  className = '',
}: {
  label?: string
  children: ReactNode
  className?: string
}) {
  return (
    <ul aria-label={label} className={`divide-y divide-line ${className}`}>
      {children}
    </ul>
  )
}

const ROW_BASE = 'flex min-h-10 min-w-0 items-center gap-3 rounded-md px-3 py-2 text-sm'

/**
 * 목록 한 행. to가 있으면 행 전체가 링크이고 마우스를 올리면 옅게 칠해진다.
 * title: 굵기 500의 한 줄 이름. meta: 이름 옆(넓은 화면)이나 아래(좁은 화면)의 작은 회색 글자·건수 줄.
 * badges: 이름 옆 꼬리표(주의가 필요한 것만). trailing: 오른쪽 끝(링크 밖의 버튼이나 상태 글자).
 * 링크 행 안에 버튼을 넣지 않는다. 버튼은 trailing에 둔다.
 */
export function ListRow({
  to,
  title,
  meta,
  badges,
  trailing,
  current = false,
  ariaLabel,
}: {
  to?: To
  title: ReactNode
  meta?: ReactNode
  badges?: ReactNode
  trailing?: ReactNode
  /** 지금 보고 있는 행이면 bg-active와 aria-current */
  current?: boolean
  ariaLabel?: string
}) {
  const body = (
    <div className="flex min-w-0 flex-1 flex-col gap-1 sm:flex-row sm:flex-wrap sm:items-center sm:gap-x-3">
      <div className="flex min-w-0 flex-wrap items-center gap-1.5">
        <span className="min-w-0 font-medium break-words text-ink">{title}</span>
        {badges}
      </div>
      {meta && <div className="min-w-0 text-xs text-sub tabular-nums">{meta}</div>}
    </div>
  )
  return (
    <li className="flex min-w-0 items-center gap-2 py-0.5">
      {to ? (
        <Link
          to={to}
          aria-label={ariaLabel}
          aria-current={current ? 'page' : undefined}
          className={`${ROW_BASE} flex-1 transition-colors duration-100 ${current ? 'bg-active' : 'hover:bg-hover'}`}
        >
          {body}
        </Link>
      ) : (
        <div className={`${ROW_BASE} flex-1`}>
          {body}
        </div>
      )}
      {trailing && <div className="flex shrink-0 items-center gap-2 pr-1">{trailing}</div>}
    </li>
  )
}
