import { useContext, type ReactNode } from 'react'
import { SectionLabel } from './Page'
import { SectionLevelContext } from './sectionLevel'

/**
 * 이슈 상세의 한 구역. 상자로 감싸지 않고 구역 이름(13px 500 회색) + 내용으로만 나눈다 (DESIGN 6장).
 * 구역 이름은 기본 h2(화면 제목 h1 바로 아래)이고, SectionLevelContext로 한 단계 내릴 수 있다.
 */
export function Section({
  title,
  aside,
  children,
}: {
  title: string
  aside?: ReactNode
  children: ReactNode
}) {
  const level = useContext(SectionLevelContext)
  return (
    <section className="space-y-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <SectionLabel as={level}>{title}</SectionLabel>
        {aside}
      </div>
      <div className="text-sm text-ink break-words">{children}</div>
    </section>
  )
}
