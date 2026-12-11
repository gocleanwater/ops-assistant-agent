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

/**
 * 글 한 줄 (기능명세서 5.3의 7번, DESIGN 6.5). 본문 전체 보기·복사·내려받기는 두지 않는다.
 * 상자 없이 위아래 12px 여백만 둔다. 글 사이의 선은 목록 쪽에서 `divide-y divide-line`으로 긋는다.
 */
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
    <div className="flex items-start gap-3 py-3 text-ink">
      <div className="min-w-0 flex-1 space-y-2 break-words">
        <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
          <ChannelBadge post={post} />
          <span className="text-xs text-sub">
            {meta.filter((m) => m !== null).join(' · ')}
          </span>
        </div>
        {/* 인용 모양. 발췌 글자는 이 상자에 바로 두어, 이 상자의 부모가 글 한 줄 전체가 되게 한다 */}
        <div className="border-l-[3px] border-line-strong pl-3 text-body text-ink">
          {post.excerpt}
          {post.excerptTruncated ? '…' : ''}
          {post.excerptKo && (
            <p className="mt-1 text-sm text-sub">
              <span className="mr-1 text-xs text-faint">({MACHINE_TRANSLATION})</span>
              {post.excerptKo}
            </p>
          )}
        </div>
        <div className="flex flex-wrap items-center gap-1.5">
          <TypeBadge type={post.typeLabel} />
          <UrgencyBadge urgency={post.urgency} />
        </div>
        {post.urgencyReason && <p className="text-sm text-sub">{post.urgencyReason}</p>}
        {reason && <p className="text-sm text-sub">{reason}</p>}
        {post.holdReason && (
          <p className="text-sm text-sub">보류 이유: {holdReasonLabel(post.holdReason)}</p>
        )}
        {extra}
      </div>
      {actions && <div className="shrink-0">{actions}</div>}
    </div>
  )
}
