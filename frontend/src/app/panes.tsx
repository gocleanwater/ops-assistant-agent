import type { ReactNode } from 'react'

/**
 * 화면 안의 이름 있는 영역(region). 한 칸짜리 Page 안에서 내용을 위아래로 나눌 때 쓴다.
 * 영역 이름(aria-label)은 화면 낭독기와 테스트가 영역을 찾는 데 쓴다.
 * 바로 아래 자식들 사이는 gap(기본 32px)이다.
 */
export function PageRegion({
  label,
  children,
  className = 'space-y-8',
}: {
  label: string
  children: ReactNode
  className?: string
}) {
  return (
    <section aria-label={label} className={`min-w-0 ${className}`}>
      {children}
    </section>
  )
}
