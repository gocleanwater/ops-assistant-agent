import type { ReactNode } from 'react'
import type { Post } from '@/api/types'
import { formatShortDate } from '@/lib/format'
import { holdReasonLabel, langLabel } from '@/lib/labels'
import { Disclosure, ClampedText } from './Disclosure'
import { ChannelBadge, TypeBadge, UrgencyBadge } from './Badge'
import { PostSummaryLine } from './PostSummaryLine'
import { useLanguage, useT } from '@/i18n'

/**
 * 글 한 줄 (기능명세서 5.3의 7번, DESIGN 6.8). 본문 전체 보기·복사·내려받기는 두지 않는다.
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
  const t = useT()
  const { language } = useLanguage()
  const meta =
    post.channel === 'REVIEW'
      ? [
          post.market,
          post.rating === null ? null : `★ ${post.rating}`,
          post.appVersion ?? t('common.versionUnknown'),
          formatShortDate(post.postedOn),
        ]
      : [langLabel(t, post.lang), formatShortDate(post.postedOn)]
  const reason = post.moved ? null : post.reason
  const hasReasons = Boolean(post.urgencyReason || reason)

  return (
    <div className="flex items-start gap-3 py-3 text-ink">
      <div className="min-w-0 flex-1 space-y-2 break-words">
        <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
          <ChannelBadge post={post} />
          <span className="text-xs text-sub">
            {meta.filter((m) => m !== null).join(' · ')}
          </span>
        </div>
        {/* 인용 모양. 발췌 글 요소의 부모가 글 한 줄 전체(채널 꼬리표 포함)가 되게 한다.
            기계 번역은 예전처럼 같은 인용 상자 안 발췌 아래에 두고, "발췌 더 보기" 하나로 함께 펼친다 */}
        <ClampedText
          text={`${post.excerpt}${post.excerptTruncated ? '…' : ''}`}
          moreLabel={t('post.moreExcerpt')}
          lang={post.lang}
          className="border-l-[3px] border-line-strong pl-3 text-body text-ink"
          after={
            post.excerptKo && (
              <span lang="ko" className="mt-1 block text-sm text-sub">
                <span lang={language} className="mr-1 text-xs text-faint">({t('common.machineTranslation')})</span>
                {post.excerptKo}
              </span>
            )
          }
        />

        <PostSummaryLine summary={post.summary} postLang={post.lang} />

        <div className="flex flex-wrap items-center gap-1.5">
          <TypeBadge type={post.typeLabel} />
          <UrgencyBadge urgency={post.urgency} />
          {post.moved && <span className="text-sm text-sub">{t('common.movedReason')}</span>}
        </div>
        {post.holdReason && (
          <p className="text-sm text-sub">{t('post.holdReason', { reason: holdReasonLabel(t, post.holdReason) })}</p>
        )}
        {hasReasons && (
          <Disclosure summary={t('post.showReasons')}>
            <div className="space-y-1">
              {post.urgencyReason && <p className="text-sm text-sub">{post.urgencyReason}</p>}
              {reason && <p className="text-sm text-sub">{reason}</p>}
            </div>
          </Disclosure>
        )}
        {extra}
      </div>
      {actions && <div className="shrink-0">{actions}</div>}
    </div>
  )
}
