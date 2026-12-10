import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import type { ChannelCounts, PendingPost } from '@/api/types'
import { holdsPath, ungroupedPath } from '@/app/paths'
import { Badge, ChannelBadge } from '@/components/Badge'
import { Button } from '@/components/Button'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { langLabel } from '@/lib/labels'
import { IssueCard } from './IssueCard'
import { NOT_CONNECTED_TITLE, UpdateRow } from './UpdateRow'
import { useTimeline } from './useTimeline'

export const PLAY_LABEL = '넣기'
export const REPLAY_LABEL = '다시 보기'
export const PROCESS_EMPTY_NOTE = '새 글을 넣으면 처리 과정이 여기에 쌓입니다.'

const countsText = (counts: ChannelCounts) => `리뷰 ${counts.review} · 문의 ${counts.inquiry}`

function PendingPostRow({
  post,
  onPlay,
  locked,
}: {
  post: PendingPost
  onPlay?: (postId: string) => void
  /** 재생 중이면 잠근다 */
  locked: boolean
}) {
  return (
    <li className="space-y-1 rounded-md border border-gray-200 bg-white p-2 text-sm">
      <div className="flex flex-wrap items-center gap-1">
        <ChannelBadge post={post} />
        <Badge>{langLabel(post.lang)}</Badge>
      </div>
      <p className="break-words text-gray-800">{post.preview}</p>
      <Button
        disabled={!onPlay || locked}
        title={onPlay ? undefined : NOT_CONNECTED_TITLE}
        onClick={() => onPlay?.(post.id)}
      >
        {post.played ? REPLAY_LABEL : PLAY_LABEL}
      </Button>
    </li>
  )
}

/** 왼쪽 단: 업데이트 타임라인 (02-functional-spec 5.2) */
export function TimelinePanel({
  packageId,
  selectedIssueId,
  onPlayPendingPost,
  onRegisterReleaseNote,
  processSlot,
  replayBusy = false,
}: {
  packageId: string
  selectedIssueId?: string
  onPlayPendingPost?: (postId: string) => void
  onRegisterReleaseNote?: (updateId: string) => void
  /** 처리 과정 영역에 들어갈 내용. 없으면 안내 문구 */
  processSlot?: ReactNode
  /** 재생 중(시작·진행)이면 모든 넣기·다시 보기·릴리스 노트 등록 버튼을 잠근다 */
  replayBusy?: boolean
}) {
  const timeline = useTimeline(packageId)

  let body: ReactNode
  if (timeline.isPending) {
    body = <LoadingBlock />
  } else if (timeline.isError) {
    body = <ErrorNotice error={timeline.error} onRetry={() => void timeline.refetch()} />
  } else {
    const data = timeline.data
    body = (
      <>
        <div className="space-y-1 text-sm">
          <Link
            to={holdsPath(packageId)}
            className="block rounded-md border border-gray-200 bg-white p-2 font-medium text-gray-900 hover:bg-gray-50"
          >
            보류: {countsText(data.holdCounts)}
          </Link>
          <Link
            to={ungroupedPath(packageId)}
            className="block rounded-md border border-gray-200 bg-white p-2 font-medium text-gray-900 hover:bg-gray-50"
          >
            긴급 높음(묶이지 않음): {countsText(data.ungroupedHighCounts)}
          </Link>
        </div>

        <section aria-label="새 글 넣기" className="space-y-2">
          <h2 className="text-sm font-semibold text-gray-900">새 글 넣기</h2>
          <ul className="space-y-2">
            {data.pendingPosts.map((post) => (
              <PendingPostRow key={post.id} post={post} onPlay={onPlayPendingPost} locked={replayBusy} />
            ))}
          </ul>
        </section>

        <section aria-label="업데이트 목록" className="space-y-2">
          {data.updates.map((update) => (
            <UpdateRow
              key={update.id}
              packageId={packageId}
              update={update}
              selectedIssueId={selectedIssueId}
              onRegisterReleaseNote={onRegisterReleaseNote}
              locked={replayBusy}
            />
          ))}
        </section>

        {data.unboundIssues.length > 0 && (
          <section aria-label="업데이트에 묶이지 않은 이슈" className="space-y-2">
            <h2 className="text-sm font-semibold text-gray-900">업데이트에 묶이지 않은 이슈</h2>
            <ul className="space-y-2">
              {data.unboundIssues.map((issue) => (
                <IssueCard
                  key={issue.id}
                  packageId={packageId}
                  issue={issue}
                  selected={issue.id === selectedIssueId}
                />
              ))}
            </ul>
          </section>
        )}
      </>
    )
  }

  return (
    <div className="min-w-0 space-y-3">
      {body}
      <section aria-label="처리 과정" className="space-y-1 rounded-lg border border-gray-200 bg-white p-3">
        <h2 className="text-sm font-semibold text-gray-900">처리 과정</h2>
        {processSlot ?? <p className="text-sm text-gray-500">{PROCESS_EMPTY_NOTE}</p>}
      </section>
    </div>
  )
}
