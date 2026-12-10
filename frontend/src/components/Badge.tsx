import type { ReactNode } from 'react'
import type { Post, TypeLabel as TypeLabelValue, Urgency, IssueStatus, DraftStatus } from '@/api/types'
import {
  NO_URGENCY,
  REAL_REVIEW_BADGE,
  SYNTHETIC_BADGE,
  draftStatusLabel,
  issueStatusLabel,
  typeLabel,
  urgencyLabel,
} from '@/lib/labels'

export type BadgeTone = 'neutral' | 'synthetic' | 'real' | 'danger' | 'warn' | 'info' | 'success'

const TONE_CLASSES: Record<BadgeTone, string> = {
  neutral: 'bg-gray-100 text-gray-700 border-gray-300',
  synthetic: 'bg-amber-50 text-amber-800 border-amber-300',
  real: 'bg-emerald-50 text-emerald-800 border-emerald-300',
  danger: 'bg-red-600 text-white border-red-700',
  warn: 'bg-orange-50 text-orange-800 border-orange-300',
  info: 'bg-indigo-50 text-indigo-800 border-indigo-300',
  success: 'bg-green-50 text-green-800 border-green-300',
}

/** 작은 둥근 꼬리표. 색만으로 뜻을 전하지 않도록 글자를 항상 둔다. */
export function Badge({ tone = 'neutral', children }: { tone?: BadgeTone; children: ReactNode }) {
  return (
    <span
      className={`inline-flex items-center rounded-full border px-2 py-0.5 text-xs font-medium break-words ${TONE_CLASSES[tone]}`}
    >
      {children}
    </span>
  )
}

export function SyntheticBadge() {
  return <Badge tone="synthetic">{SYNTHETIC_BADGE}</Badge>
}

export function ChannelBadge({ post }: { post: Pick<Post, 'channel' | 'synthetic'> }) {
  if (post.channel === 'REVIEW') return <Badge tone="real">{REAL_REVIEW_BADGE}</Badge>
  if (post.synthetic) return <SyntheticBadge />
  return <Badge>문의</Badge>
}

export function UrgencyBadge({ urgency }: { urgency: Urgency | null }) {
  if (urgency === null) {
    return <span className="text-xs text-gray-400">{NO_URGENCY}</span>
  }
  const tone: BadgeTone = urgency === 'HIGH' ? 'danger' : urgency === 'NORMAL' ? 'warn' : 'neutral'
  return <Badge tone={tone}>{urgencyLabel(urgency)}</Badge>
}

export function TypeBadge({ type }: { type: TypeLabelValue | null }) {
  return <Badge tone={type === null ? 'neutral' : 'info'}>{typeLabel(type)}</Badge>
}

export function IssueStatusBadge({ status }: { status: IssueStatus }) {
  const tone: BadgeTone = status === 'OPEN' ? 'warn' : 'success'
  return <Badge tone={tone}>{issueStatusLabel(status)}</Badge>
}

export function DraftStatusBadge({ status }: { status: DraftStatus }) {
  const tone: BadgeTone =
    status === 'APPROVED' ? 'success' : status === 'PENDING' ? 'warn' : 'neutral'
  return <Badge tone={tone}>{draftStatusLabel(status)}</Badge>
}
