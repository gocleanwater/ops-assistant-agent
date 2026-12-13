import type { ReactNode } from 'react'
import { useParams } from 'react-router-dom'
import type { PendingPost } from '@/api/types'
import { useTimeline } from '@/api/hooks'
import { Badge, ChannelBadge } from '@/components/Badge'
import { Button } from '@/components/Button'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { EmptyNote, Page, SectionLabel } from '@/components/Page'
import { langLabel } from '@/lib/labels'
import {
  PENDING_EMPTY_NOTE,
  PENDING_REGION_LABEL,
  PLAY_LABEL,
  PROCESS_REGION_LABEL,
  REPLAY_LABEL,
  REPLAY_TITLE,
} from './constants'
import { ProcessPanel } from './ProcessPanel'
import { useReplay } from './replayContext'

/** 넣을 글 한 행: 꼬리표(채널, 언어), 본문 앞부분 두 줄, 오른쪽에 넣기/다시 보기 */
function PendingPostRow({
  post,
  onPlay,
  locked,
}: {
  post: PendingPost
  onPlay: (postId: string) => void
  /** 재생 중이면 잠근다 */
  locked: boolean
}) {
  return (
    <li className="flex items-start gap-3 rounded-md px-3 py-3">
      <div className="min-w-0 flex-1 space-y-1.5">
        <div className="flex flex-wrap items-center gap-1">
          <ChannelBadge post={post} />
          <Badge>{langLabel(post.lang)}</Badge>
        </div>
        <p lang={post.lang} className="line-clamp-2 text-sm leading-normal break-words text-ink">
          {post.preview}
        </p>
      </div>
      <Button
        size="sm"
        disabled={locked}
        onClick={() => onPlay(post.id)}
        // 행마다 같은 글자라 이름에 글 ID를 붙인다. 보이는 글자로 시작한다
        aria-label={`${post.played ? REPLAY_LABEL : PLAY_LABEL} (글 ${post.id})`}
        className="shrink-0"
      >
        {post.played ? REPLAY_LABEL : PLAY_LABEL}
      </Button>
    </li>
  )
}

/**
 * 새 글 넣기 화면. 왼쪽 칸에 넣을 글 목록, 오른쪽 칸에 처리 과정. 좁은 화면에서는 위아래로 쌓는다.
 * 재생 상태는 틀의 ReplayProvider에 있어 다른 화면에 다녀와도 이어진다.
 */
export function ReplayRoute() {
  const { packageId = '' } = useParams()
  const timeline = useTimeline(packageId)
  const replay = useReplay()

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
        {timeline.data.pendingPosts.length === 0 ? (
          <EmptyNote>{PENDING_EMPTY_NOTE}</EmptyNote>
        ) : (
          <ul className="divide-y divide-line">
            {timeline.data.pendingPosts.map((post) => (
              <PendingPostRow key={post.id} post={post} onPlay={replay.playPost} locked={replay.busy} />
            ))}
          </ul>
        )}
      </>
    )
  }

  return (
    <Page title={REPLAY_TITLE} width="wide">
      <div className="grid grid-cols-1 gap-10 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)] lg:gap-12">
        <section aria-label={PENDING_REGION_LABEL} className="min-w-0 space-y-2">
          {list}
        </section>
        <section
          aria-label={PROCESS_REGION_LABEL}
          className="min-w-0 space-y-3 border-t border-line pt-6 lg:border-t-0 lg:border-l lg:pt-0 lg:pl-12"
        >
          <SectionLabel>{PROCESS_REGION_LABEL}</SectionLabel>
          <ProcessPanel packageId={packageId} />
        </section>
      </div>
    </Page>
  )
}
