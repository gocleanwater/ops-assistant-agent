import type { ReactNode } from 'react'
import type { Post } from '@/api/types'
import { formatShortDate } from '@/lib/format'
import {
  MACHINE_TRANSLATION,
  MOVED_REASON,
  VERSION_UNKNOWN,
  holdReasonLabel,
  langLabel,
} from '@/lib/labels'
import { ChannelBadge, TypeBadge, UrgencyBadge } from './Badge'

/** 글 한 줄 (기능명세서 5.3의 7번). 본문 전체 보기·복사·내려받기는 두지 않는다. */
export function PostRow({
  post,
  actions,
  extra,
}: {
  post: Post
  actions?: ReactNode
  extra?: ReactNode
}) {
  const meta =
    post.channel === 'REVIEW'
      ? [
          post.market,
          post.rating === null ? null : `★ ${post.rating}`,
          post.appVersion ?? VERSION_UNKNOWN,
          formatShortDate(post.postedOn),
        ]
      : [langLabel(post.lang), formatShortDate(post.postedOn)]
  const reason = post.moved ? MOVED_REASON : post.reason

  return (
    <div className="flex flex-col gap-2 rounded-lg border border-gray-200 bg-white p-3 sm:flex-row sm:items-start sm:justify-between">
      <div className="min-w-0 flex-1 space-y-1.5 break-words">
        <div className="flex flex-wrap items-center gap-1.5">
          <ChannelBadge post={post} />
          <span className="text-xs text-gray-600">
            {meta.filter((m) => m !== null).join(' · ')}
          </span>
        </div>
        <p className="text-sm text-gray-900">
          {post.excerpt}
          {post.excerptTruncated ? '…' : ''}
        </p>
        {post.excerptKo && (
          <p className="text-sm text-gray-600">
            <span className="mr-1 text-xs text-gray-500">({MACHINE_TRANSLATION})</span>
            {post.excerptKo}
          </p>
        )}
        <div className="flex flex-wrap items-center gap-1.5">
          <TypeBadge type={post.typeLabel} />
          <UrgencyBadge urgency={post.urgency} />
        </div>
        {post.urgencyReason && (
          <p className="text-xs text-gray-600">{post.urgencyReason}</p>
        )}
        {reason && <p className="text-xs text-gray-600">{reason}</p>}
        {post.holdReason && (
          <p className="text-xs text-gray-700">보류 이유: {holdReasonLabel(post.holdReason)}</p>
        )}
        {extra}
      </div>
      {actions && <div className="shrink-0">{actions}</div>}
    </div>
  )
}
