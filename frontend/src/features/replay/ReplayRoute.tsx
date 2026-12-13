import type { ReactNode } from 'react'
import { useParams } from 'react-router-dom'
import type { PendingPost } from '@/api/types'
import { useTimeline } from '@/api/hooks'
import { Badge, ChannelBadge } from '@/components/Badge'
import { Button } from '@/components/Button'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { EmptyNote, Page, SectionLabel } from '@/components/Page'
import { langLabel } from '@/lib/labels'
import { BatchPanel } from './BatchPanel'
import { batchStatusText } from './constants'
import { ProcessPanel } from './ProcessPanel'
import { useReplay } from './replayContext'
import { useT } from '@/i18n'

/** 수집한 글 한 행: 꼬리표(채널, 언어, 넣음), 본문 앞부분 두 줄, 오른쪽에 넣기/다시 보기. 넣은 글은 옅은 바탕과 연한 글자색(대비 4.5 이상)으로 구분 */
function PendingPostRow({
  post,
  onPlay,
  locked,
}: {
  post: PendingPost
  onPlay: (postId: string) => void
  /** 재생 중이거나 모두 넣기 중이면 잠근다 */
  locked: boolean
}) {
  const t = useT()
  return (
    <li className={`flex items-start gap-3 rounded-md px-3 py-3 ${post.played ? 'bg-hover' : ''}`}>
      <div className="min-w-0 flex-1 space-y-1.5">
        <div className="flex flex-wrap items-center gap-1">
          <ChannelBadge post={post} />
          <Badge>{langLabel(t, post.lang)}</Badge>
          {post.played && <Badge tone="gray">{t('replay.playedBadge')}</Badge>}
        </div>
        <p
          lang={post.lang}
          className={`line-clamp-2 text-sm leading-normal break-words ${post.played ? 'text-sub' : 'text-ink'}`}
        >
          {post.preview}
        </p>
      </div>
      <Button
        size="sm"
        disabled={locked}
        onClick={() => onPlay(post.id)}
        // 행마다 같은 글자라 이름에 글 ID를 붙인다. 보이는 글자로 시작한다
        aria-label={t('replay.playAria', {
          action: post.played ? t('replay.replayLabel') : t('replay.playLabel'),
          id: post.id,
        })}
        className="shrink-0"
      >
        {post.played ? t('replay.replayLabel') : t('replay.playLabel')}
      </Button>
    </li>
  )
}

/**
 * 수집함 화면. 운영에서는 리뷰와 문의를 일정한 주기로 읽어 와 모으는 곳이고, 시연에서는 미리 모아 둔 글(재생 대기 글)을 보인다.
 * 왼쪽 칸에 수집한 글 목록과 "모두 넣기", 오른쪽 칸에 처리 과정(글 하나) 또는 모두 넣기 진행. 좁은 화면에서는 위아래로 쌓는다.
 * 재생 상태는 틀의 ReplayProvider에 있어 다른 화면에 다녀와도 이어진다.
 */
export function ReplayRoute() {
  const t = useT()
  const { packageId = '' } = useParams()
  const timeline = useTimeline(packageId)
  const replay = useReplay()
  const posts = timeline.data?.pendingPosts ?? []
  const hasUnplayed = posts.some((post) => !post.played)

  let list: ReactNode
  if (timeline.isPending) {
    list = <LoadingBlock />
  } else if (!timeline.data) {
    list = <ErrorNotice error={timeline.error} onRetry={() => void timeline.refetch()} />
  } else {
    list = (
      <>
        {timeline.isError && (
          <ErrorNotice error={timeline.error} onRetry={() => void timeline.refetch()} />
        )}
        {posts.length === 0 ? (
          <EmptyNote>{t('replay.pendingEmptyNote')}</EmptyNote>
        ) : (
          <ul className="divide-y divide-line">
            {posts.map((post) => (
              <PendingPostRow key={post.id} post={post} onPlay={replay.playPost} locked={replay.busy} />
            ))}
          </ul>
        )}
      </>
    )
  }

  // 잠긴 이유: 넣는 중이면 그것을, 넣을 글이 없으면 그것을 버튼 옆에 적는다
  let playAllNote: string | null = null
  if (replay.busy) playAllNote = t('replay.lockedNote')
  else if (timeline.data && posts.length > 0 && !hasUnplayed) playAllNote = t('replay.allPlayedNote')

  return (
    <Page
      title={t('replay.replayTitle')}
      width="wide"
      meta={<p className="max-w-[640px]">{t('replay.inboxIntro')}</p>}
    >
      <div className="grid grid-cols-1 gap-10 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)] lg:gap-12">
        <section aria-label={t('replay.pendingRegionLabel')} className="min-w-0 space-y-2">
          <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-2 px-3">
            <SectionLabel>{t('replay.pendingRegionLabel')}</SectionLabel>
            <Button
              variant="primary"
              size="sm"
              disabled={replay.busy || !hasUnplayed}
              onClick={replay.playAll}
              aria-describedby={playAllNote ? 'replay-play-all-note' : undefined}
            >
              {t('replay.playAllLabel')}
            </Button>
          </div>
          {playAllNote && (
            <p id="replay-play-all-note" className="px-3 text-xs text-sub">
              {playAllNote}
            </p>
          )}
          {list}
        </section>
        <section
          aria-label={t('replay.processRegionLabel')}
          className="min-w-0 space-y-3 border-t border-line pt-6 lg:border-t-0 lg:border-l lg:pt-0 lg:pl-12"
        >
          <SectionLabel>{t('replay.processRegionLabel')}</SectionLabel>
          {/* 모두 넣기 진행 알림. 화면 낭독기가 읽도록 영역은 늘 두고 글자만 바꾼다 */}
          <p role="status" aria-live="polite" className="text-sm font-medium text-ink">
            {batchStatusText(t, replay.batch)}
          </p>
          {replay.batch.phase === 'idle' ? (
            <ProcessPanel packageId={packageId} />
          ) : (
            <BatchPanel packageId={packageId} />
          )}
        </section>
      </div>
    </Page>
  )
}
