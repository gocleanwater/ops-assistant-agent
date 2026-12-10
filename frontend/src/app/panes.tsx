import type { ReactNode } from 'react'

/** 세 단 화면에서 둘째 칸. 좁은 화면에서는 타임라인 아래에 쌓인다. */
export function CenterPane({ label, children }: { label: string; children: ReactNode }) {
  return (
    <section aria-label={label} data-pane="center" className="min-w-0 space-y-3">
      {children}
    </section>
  )
}

/** 세 단 화면에서 셋째 칸 */
export function RightPane({ label, children }: { label: string; children: ReactNode }) {
  return (
    <section aria-label={label} data-pane="right" className="min-w-0 space-y-3">
      {children}
    </section>
  )
}
