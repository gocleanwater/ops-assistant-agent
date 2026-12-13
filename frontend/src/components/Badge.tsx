import type { ReactNode } from 'react'
import type { Post, TypeLabel as TypeLabelValue, Urgency, IssueStatus, DraftStatus } from '@/api/types'
import { draftStatusLabel, issueStatusLabel, typeLabel, urgencyLabel } from '@/lib/labels'
import { useT } from '@/i18n'

/** 색 이름 꼬리표 (DESIGN.md 2장 꼬리표 색 표) */
export type BadgeColor = 'gray' | 'yellow' | 'green' | 'blue' | 'orange' | 'red' | 'purple'

/**
 * 뜻 이름(neutral …)은 예전 이름을 그대로 둔 별칭이다.
 * neutral=회색, synthetic=노랑, real=초록, danger=빨강(연한 빨강), warn=주황, info=파랑, success=초록
 */
export type BadgeTone =
  | BadgeColor
  | 'neutral'
  | 'synthetic'
  | 'real'
  | 'danger'
  | 'warn'
  | 'info'
  | 'success'

export const COLOR_CLASSES: Record<BadgeColor, string> = {
  gray: 'bg-tag-gray-bg text-tag-gray-fg',
  yellow: 'bg-tag-yellow-bg text-tag-yellow-fg',
  green: 'bg-tag-green-bg text-tag-green-fg',
  blue: 'bg-tag-blue-bg text-tag-blue-fg',
  orange: 'bg-tag-orange-bg text-tag-orange-fg',
  red: 'bg-tag-red-bg text-tag-red-fg',
  purple: 'bg-tag-purple-bg text-tag-purple-fg',
}

const TONE_COLOR: Record<BadgeTone, BadgeColor> = {
  gray: 'gray',
  yellow: 'yellow',
  green: 'green',
  blue: 'blue',
  orange: 'orange',
  red: 'red',
  purple: 'purple',
  neutral: 'gray',
  synthetic: 'yellow',
  real: 'green',
  danger: 'red',
  warn: 'orange',
  info: 'blue',
  success: 'green',
}

/** 작은 꼬리표: 연한 바탕 + 진한 글자, 테두리 없음. 색만으로 뜻을 전하지 않도록 글자를 항상 둔다. */
export function Badge({ tone = 'neutral', children }: { tone?: BadgeTone; children: ReactNode }) {
  return (
    <span
      className={`inline-flex min-h-5 max-w-full items-center rounded px-1.5 text-xs leading-[1.4] font-medium break-words whitespace-normal ${COLOR_CLASSES[TONE_COLOR[tone]]}`}
    >
      {children}
    </span>
  )
}

export function SyntheticBadge() {
  const t = useT()
  return <Badge tone="synthetic">{t('common.syntheticBadge')}</Badge>
}

export function ChannelBadge({ post }: { post: Pick<Post, 'channel' | 'synthetic'> }) {
  const t = useT()
  if (post.channel === 'REVIEW') return <Badge tone="real">{t('common.realReviewBadge')}</Badge>
  if (post.synthetic) return <SyntheticBadge />
  return <Badge>{t('common.inquiryBadge')}</Badge>
}

export function UrgencyBadge({ urgency }: { urgency: Urgency | null }) {
  const t = useT()
  if (urgency === null) {
    return <span className="text-xs text-faint">{t('common.noUrgency')}</span>
  }
  const tone: BadgeTone = urgency === 'HIGH' ? 'danger' : urgency === 'NORMAL' ? 'warn' : 'neutral'
  return <Badge tone={tone}>{urgencyLabel(t, urgency)}</Badge>
}

/** 값이 없으면("유형 없음") 꼬리표가 아니라 옅은 글자다 (DESIGN 6.6) */
export function TypeBadge({ type }: { type: TypeLabelValue | null }) {
  const t = useT()
  if (type === null) {
    return <span className="text-xs text-faint">{typeLabel(t, type)}</span>
  }
  return <Badge tone="blue">{typeLabel(t, type)}</Badge>
}

/** 열림=주황, 티켓 승인=초록, 해결·답변(닫힘 계열)=회색 */
export function IssueStatusBadge({ status }: { status: IssueStatus }) {
  const t = useT()
  const tone: BadgeTone =
    status === 'OPEN' ? 'orange' : status === 'TICKET_APPROVED' ? 'green' : 'gray'
  return <Badge tone={tone}>{issueStatusLabel(t, status)}</Badge>
}

/** 승인 대기=주황, 승인됨=초록, 반려됨=빨강, 취소=회색. 승인 전 상태에는 초록을 쓰지 않는다 */
export function DraftStatusBadge({ status }: { status: DraftStatus }) {
  const t = useT()
  const tone: BadgeTone =
    status === 'APPROVED'
      ? 'green'
      : status === 'PENDING'
        ? 'orange'
        : status === 'REJECTED'
          ? 'red'
          : 'gray'
  return <Badge tone={tone}>{draftStatusLabel(t, status)}</Badge>
}
