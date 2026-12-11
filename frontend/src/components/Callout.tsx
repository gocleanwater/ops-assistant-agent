import type { HTMLAttributes, ReactNode } from 'react'
import { COLOR_CLASSES, type BadgeColor } from './Badge'

export type CalloutTone = BadgeColor

/**
 * 안내 상자 (DESIGN 6.7): 연한 바탕 + 안쪽 여백 12px 16px + 모서리 6px, 테두리 없음.
 * gray는 `bg-field` 바탕에 기본 글자색, 다른 색은 꼬리표 색 표의 연한 바탕 + 진한 글자다.
 * role, aria-* 등 나머지 속성은 그대로 div에 넘긴다.
 */
export function Callout({
  tone = 'gray',
  className = '',
  children,
  ...rest
}: { tone?: CalloutTone; children: ReactNode } & HTMLAttributes<HTMLDivElement>) {
  const color = tone === 'gray' ? 'bg-field text-ink' : COLOR_CLASSES[tone]
  return (
    <div className={`rounded-md px-4 py-3 text-sm break-words ${color} ${className}`} {...rest}>
      {children}
    </div>
  )
}
