import type { ReactNode } from 'react'

/**
 * 세 단 화면에서 둘째 칸. 좁은 화면에서는 타임라인 아래에 쌓인다.
 * 흰 면, 본문 폭 최대 760px. 넓은 화면에서는 이 단만 따로 스크롤한다 (DESIGN 5장).
 * 바로 아래 자식들 사이는 32px(구역 간격)이다.
 */
export function CenterPane({ label, children }: { label: string; children: ReactNode }) {
  return (
    <section
      aria-label={label}
      data-pane="center"
      className="min-w-0 bg-bg px-4 pt-5 pb-12 md:px-12 md:pt-8 xl:overflow-y-auto xl:px-8 2xl:px-12"
    >
      <div className="mx-auto w-full max-w-[760px] space-y-8">{children}</div>
    </section>
  )
}

/**
 * 세 단 화면에서 셋째 칸(사이드 피크). 흰 면에 왼쪽 선 하나로만 나뉜다.
 * 바로 아래 자식들 사이는 24px(초안 덩어리 간격)이다.
 */
export function RightPane({ label, children }: { label: string; children: ReactNode }) {
  return (
    <section
      aria-label={label}
      data-pane="right"
      className="min-w-0 space-y-6 bg-bg px-4 pt-5 pb-12 xl:overflow-y-auto xl:border-l xl:border-line xl:pt-6"
    >
      {children}
    </section>
  )
}
