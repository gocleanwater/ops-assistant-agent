// 모두 넣기 진행 영역. 수집함 화면(ReplayRoute)의 "처리 과정" 칸에 모두 넣기가 시작되면 ProcessPanel 대신 들어간다.
// 글마다 한 줄(미리보기, 대기 / 처리 중 / 결과)이고, 끝난 글의 다섯 단계는 접어 둔다.
// 결과 문구와 링크는 run.completed가 준 값(결과 종류, 이슈 ID)과 타임라인의 이슈 제목으로만 만든다.

import { useEffect, useRef } from 'react'
import { Link } from 'react-router-dom'
import { useTimeline } from '@/api/hooks'
import type { PendingPost, Timeline } from '@/api/types'
import { holdsPath, issuePath } from '@/app/paths'
import { Badge, ChannelBadge } from '@/components/Badge'
import { Button } from '@/components/Button'
import { ClampedText, Disclosure } from '@/components/Disclosure'
import { holdReasonLabel } from '@/lib/labels'
import { useT } from '@/i18n'
import { LINK_CLASS, WIDE_QUERY, findIssueTitle, stepName } from './constants'
import { ArrivedStep } from './ProcessPanel'
import {
  isBatchActive,
  replayMessage,
  useReplay,
  type BatchItem,
  type ReplayState,
} from './replayContext'

/** 끝난 글의 결과 한 줄 */
function DoneLine({
  packageId,
  item,
  timeline,
}: {
  packageId: string
  item: BatchItem
  timeline: Timeline | undefined
}) {
  const t = useT()
  const post = item.result?.post
  const note = item.result && !item.result.applied ? t('replay.alreadyAppliedNote') : replayMessage(t, item)
  let line
  if (!post) {
    // 끊긴 뒤 타임라인으로 반영을 확인했거나, 서버가 글 없이 끝낸 재생
    line = (
      <span>{item.result ? t('replay.notAppliedResultText') : (replayMessage(t, item) ?? t('replay.notAppliedResultText'))}</span>
    )
  } else if ((post.result === 'ATTACHED' || post.result === 'NEW_ISSUE') && post.issueId) {
    const title = findIssueTitle(timeline, post.issueId)
    const text =
      post.result === 'NEW_ISSUE' ? t('replay.batchNewIssue', { title }) : t('replay.batchAttached', { title })
    line = (
      <Link
        to={issuePath(packageId, post.issueId)}
        aria-label={t('replay.playAria', { action: text, id: item.postId })}
        className={LINK_CLASS}
      >
        {text}
      </Link>
    )
  } else if (post.result === 'HOLD') {
    line = (
      <>
        <Link
          to={holdsPath(packageId)}
          aria-label={t('replay.playAria', { action: t('replay.batchHold'), id: item.postId })}
          className={LINK_CLASS}
        >
          {t('replay.batchHold')}
        </Link>
        {post.holdReason && <span className="text-sub"> ({holdReasonLabel(t, post.holdReason)})</span>}
      </>
    )
  } else {
    line = (
      <span>{post.result === 'NOT_GROUPED' ? t('replay.batchNotGrouped') : t('replay.batchUnprocessed')}</span>
    )
  }
  return (
    <div className="space-y-1">
      <p className="break-words">{line}</p>
      {note && post && <p className="break-words text-sub">{note}</p>}
      <Disclosure
        summary={t('replay.batchStepsSummary')}
        // 행마다 같은 글자라 이름에 글 ID를 붙인다
        summaryAriaLabel={t('replay.playAria', { action: t('replay.batchStepsSummary'), id: item.postId })}
      >
        <div className="space-y-2">
          <ol
            aria-label={t('replay.batchStepsLabel', { id: item.postId })}
            className="space-y-2 border-l border-line-strong pl-4 leading-normal"
          >
            {item.steps.map((step, index) => (
              <ArrivedStep key={`${index}-${step.seq}`} step={step} />
            ))}
          </ol>
          {post?.reason && (
            <ClampedText
              text={post.reason}
              prefix={t('replay.reasonPrefix')}
              lines={3}
              moreLabel={t('replay.moreReason')}
              buttonAriaLabel={(label) => t('replay.playAria', { action: label, id: item.postId })}
              className="break-words text-sub"
            />
          )}
        </div>
      </Disclosure>
    </div>
  )
}

/** 글 한 줄의 상태 */
function ItemStatus({
  packageId,
  item,
  state,
  timeline,
}: {
  packageId: string
  item: BatchItem
  state: ReplayState
  timeline: Timeline | undefined
}) {
  const t = useT()
  if (item.status === 'waiting') return <p className="text-faint">{t('replay.batchWaiting')}</p>
  if (item.status === 'running') {
    // 도착한 단계 바로 다음 하나가 지금 처리 중인 단계다
    const code = state.runSeq === item.runSeq ? state.plannedSteps[state.steps.length] : undefined
    return (
      <p className="font-medium text-ink">
        {code ? t('replay.batchCurrentStep', { step: stepName(t, code) }) : t('replay.batchRunning')}
      </p>
    )
  }
  if (item.status === 'failed') {
    return (
      <p className="break-words font-medium text-danger">
        {t('replay.batchFailed')}
        {replayMessage(t, item) && <span className="font-normal"> · {replayMessage(t, item)}</span>}
      </p>
    )
  }
  return <DoneLine packageId={packageId} item={item} timeline={timeline} />
}

function ItemRow({
  packageId,
  item,
  post,
  state,
  timeline,
}: {
  packageId: string
  item: BatchItem
  post: PendingPost | undefined
  state: ReplayState
  timeline: Timeline | undefined
}) {
  return (
    <li
      aria-current={item.status === 'running' ? 'step' : undefined}
      className={`space-y-1.5 py-3 text-sm ${item.status === 'waiting' ? 'text-faint' : ''}`}
    >
      <div className="flex min-w-0 flex-wrap items-center gap-1">
        {post && <ChannelBadge post={post} />}
        <span lang={post?.lang} className="min-w-0 flex-1 truncate text-ink">
          {post?.preview ?? item.postId}
        </span>
      </div>
      <ItemStatus packageId={packageId} item={item} state={state} timeline={timeline} />
    </li>
  )
}

export function BatchPanel({ packageId }: { packageId: string }) {
  const t = useT()
  const { batch, state, stopAll } = useReplay()
  const timeline = useTimeline(packageId)
  const rootRef = useRef<HTMLDivElement>(null)

  // 좁은 화면에서 모두 넣기를 시작하면 이 영역으로 스크롤한다
  useEffect(() => {
    if (batch.seq === 0) return
    const wide = typeof window.matchMedia === 'function' && window.matchMedia(WIDE_QUERY).matches
    if (wide) return
    rootRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
  }, [batch.seq])

  const active = isBatchActive(batch.phase)
  const postById = new Map(timeline.data?.pendingPosts.map((post) => [post.id, post]))

  return (
    <div ref={rootRef} className="min-w-0 space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        {state.label ? <Badge tone="gray">{state.label}</Badge> : <span />}
        {active && (
          <Button size="sm" onClick={stopAll} disabled={batch.phase === 'stopping'}>
            {batch.phase === 'stopping' ? t('replay.stoppingLabel') : t('replay.stopAllLabel')}
          </Button>
        )}
      </div>
      <ol aria-label={t('replay.batchListLabel')} className="divide-y divide-line">
        {batch.items.map((item) => (
          <ItemRow
            key={item.postId}
            packageId={packageId}
            item={item}
            post={postById.get(item.postId)}
            state={state}
            timeline={timeline.data}
          />
        ))}
      </ol>
    </div>
  )
}

