import type { ReactNode } from 'react'

/** 이슈 상세의 한 구역. 상자로 감싸지 않고 제목(16px 600) + 내용으로만 나눈다 (DESIGN 6.4) */
export function Section({
  title,
  aside,
  children,
}: {
  title: string
  aside?: ReactNode
  children: ReactNode
}) {
  return (
    <section className="space-y-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-base leading-snug font-semibold text-ink">{title}</h3>
        {aside}
      </div>
      <div className="text-sm text-ink break-words">{children}</div>
    </section>
  )
}
