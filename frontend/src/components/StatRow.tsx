import type { ReactNode } from 'react'

export interface StatItem {
  label: ReactNode
  /** 서버가 준 값 그대로. 화면에서 다시 세지 않는다 */
  value: ReactNode
}

/**
 * 숫자 칸 줄 (DESIGN 6장). 그림자 카드가 아니라 세로 가는 선으로 나눈 한 줄이다.
 * 큰 숫자(24px, 숫자 줄 맞춤) 아래 작은 이름. dl 안에서 이름(dt)이 값(dd)보다 먼저 오고, 보이는 순서만 뒤집는다.
 */
export function StatRow({ items, label }: { items: StatItem[]; label?: string }) {
  return (
    <dl aria-label={label} className="flex flex-wrap divide-x divide-line">
      {items.map((item, index) => (
        <div key={index} className="flex min-w-0 flex-col-reverse gap-0.5 px-5 py-1 first:pl-0 last:pr-0">
          <dt className="text-xs leading-[1.4] text-sub">{item.label}</dt>
          <dd className="m-0 text-stat font-semibold text-ink tabular-nums">{item.value}</dd>
        </div>
      ))}
    </dl>
  )
}
