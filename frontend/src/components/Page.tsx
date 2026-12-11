import type { ReactNode } from 'react'
import { Link, type To } from 'react-router-dom'

/** 화면 제목 요소에 붙는 표시. AppShell이 경로가 바뀌면 이 요소에 초점을 옮긴다 */
export const PAGE_TITLE_ATTR = 'data-page-title'

/** 본문 폭: normal은 최대 880px 한 칸, wide는 두 칸 화면(새 글 넣기)용 최대 1200px */
export type PageWidth = 'normal' | 'wide'

const WIDTH_CLASSES: Record<PageWidth, string> = {
  normal: 'max-w-[880px]',
  wide: 'max-w-[1200px]',
}

/** 뒤로 링크: 작은 회색 글자. 화살표는 글자(←)이고 화면 낭독기는 읽지 않는다 */
export function BackLink({ to, label }: { to: To; label: string }) {
  return (
    <Link
      to={to}
      className="inline-flex min-h-9 items-center gap-1 rounded-md px-1.5 -ml-1.5 text-sm text-sub transition-colors duration-100 hover:bg-hover hover:text-ink lg:min-h-7"
    >
      <span aria-hidden="true">←</span>
      {label}
    </Link>
  )
}

/**
 * 한 화면의 틀 (DESIGN 5장). 뒤로 링크 → 제목(h1) + 오른쪽 동작 → 제목 아래 한 줄(꼬리표 등) → 본문.
 * 제목은 tabIndex=-1이라 AppShell이 경로가 바뀔 때 초점을 옮길 수 있다.
 * title이 없으면 제목 줄을 그리지 않는다(본문 안의 부품이 제목을 그리는 경우).
 */
export function Page({
  title,
  back,
  actions,
  meta,
  width = 'normal',
  children,
}: {
  title?: ReactNode
  back?: { to: To; label: string }
  /** 제목 오른쪽의 동작 버튼 자리 */
  actions?: ReactNode
  /** 제목 아래 한 줄(꼬리표, 기준일 등) */
  meta?: ReactNode
  width?: PageWidth
  children: ReactNode
}) {
  const hasHeader = Boolean(back || title || actions || meta)
  return (
    <div className={`mx-auto w-full min-w-0 px-4 pt-5 pb-16 sm:px-6 lg:px-10 lg:pt-8 ${WIDTH_CLASSES[width]}`}>
      {hasHeader && (
        <header className="mb-6 space-y-2">
          {back && <BackLink to={back.to} label={back.label} />}
          {(title || actions) && (
            <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-2">
              {title && (
                <h1
                  tabIndex={-1}
                  {...{ [PAGE_TITLE_ATTR]: '' }}
                  className="min-w-0 text-title font-semibold break-words text-ink"
                >
                  {title}
                </h1>
              )}
              {actions && <div className="flex shrink-0 flex-wrap items-center gap-2">{actions}</div>}
            </div>
          )}
          {meta && <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-sub">{meta}</div>}
        </header>
      )}
      {children}
    </div>
  )
}

/** 구역 이름: 13px / 500 / 회색 (DESIGN 3장). 상자나 색 면 없이 글자만 */
export function SectionLabel({
  as: Tag = 'h2',
  id,
  children,
  className = '',
}: {
  as?: 'h2' | 'h3' | 'h4' | 'p'
  id?: string
  children: ReactNode
  className?: string
}) {
  return (
    <Tag id={id} className={`text-[13px] leading-[1.4] font-medium text-sub ${className}`}>
      {children}
    </Tag>
  )
}

/** 비어 있음: 옅은 글자 한 줄 (DESIGN 6장 상태 표시) */
export function EmptyNote({ children }: { children: ReactNode }) {
  return <p className="py-2 text-sm text-faint">{children}</p>
}
