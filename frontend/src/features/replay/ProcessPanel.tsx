// 처리 과정 영역 (02-functional-spec 5.2 맨 아래, SC-2 ①⑤). TimelinePanel의 "처리 과정" section 안에 들어간다.

import { useEffect, useRef } from 'react'
import { Link } from 'react-router-dom'
import { useTimeline } from '@/api/hooks'
import type { PostRunCompleted, StepCompleted, Timeline } from '@/api/types'
import { holdsPath, issuePath, prepCardPath } from '@/app/paths'
import { Badge, ChannelBadge, SyntheticBadge } from '@/components/Badge'
import { Button } from '@/components/Button'
import { Callout } from '@/components/Callout'
import { PROCESS_EMPTY_NOTE } from '@/features/timeline/TimelinePanel'
import { holdReasonLabel } from '@/lib/labels'
import {
  HOLD_LINK_LABEL,
  HOLD_RESULT_TEXT,
  ISSUE_LINK_LABEL,
  NOT_GROUPED_RESULT_TEXT,
  PREP_CARD_LINK_LABEL,
  PREP_CARD_RESULT_TEXT,
  REASON_PREFIX,
  REGISTER_TARGET_LABEL,
  RESULT_GROUP_LABEL,
  RETRY_LABEL,
  RUNNING_NOTE,
  SKIPPED_NOTE,
  STEPS_LIST_LABEL,
  UNPROCESSED_RESULT_TEXT,
  attachedResultText,
  stepName,
} from './constants'
import { useReplay, type ReplayState, type ReplayTarget } from './replayContext'

/** 세 단이 되는 최소 폭(AppShell과 같은 값). 이보다 좁으면 재생 시작 때 이 영역으로 스크롤한다 */
const WIDE_QUERY = '(min-width: 1280px)'

const LINK_CLASS = 'font-medium text-accent underline underline-offset-2'

function findIssueTitle(timeline: Timeline | undefined, issueId: string): string {
  if (!timeline) return issueId
  for (const update of timeline.updates) {
    const issue = update.issues.find((i) => i.id === issueId)
    if (issue) return issue.title
  }
  return timeline.unboundIssues.find((i) => i.id === issueId)?.title ?? issueId
}

/** 무엇을 재생하는지: 글이면 채널·preview, 릴리스 노트 등록이면 업데이트 이름 */
function TargetLine({ target, timeline }: { target: ReplayTarget; timeline: Timeline | undefined }) {
  if (target.kind === 'POST') {
    const post = timeline?.pendingPosts.find((p) => p.id === target.postId)
    return (
      <div className="flex flex-wrap items-center gap-1 text-sm text-ink">
        {post && <ChannelBadge post={post} />}
        <span className="min-w-0 break-words">{post?.preview ?? target.postId}</span>
      </div>
    )
  }
  const update = timeline?.updates.find((u) => u.id === target.updateId)
  return (
    <div className="flex flex-wrap items-center gap-1 text-sm text-ink">
      <span className="font-medium">{REGISTER_TARGET_LABEL}</span>
      {update && <span className="break-words">· {update.label}</span>}
      {update?.synthetic && <SyntheticBadge />}
    </div>
  )
}

/** 도착한 단계 한 줄: 서버 label·summary 그대로 */
function ArrivedStep({ step }: { step: StepCompleted }) {
  const failed = step.status === 'FAILED'
  const skipped = step.status === 'SKIPPED'
  return (
    <li className={`break-words ${failed ? 'font-medium text-danger' : 'text-ink'}`}>
      {step.seq}. {step.label} —{' '}
      {skipped ? (
        <>
          <Badge>{SKIPPED_NOTE}</Badge>
          {step.summary && <span> {step.summary}</span>}
        </>
      ) : (
        step.summary
      )}
    </li>
  )
}

function PostResultSummary({
  packageId,
  result,
  timeline,
}: {
  packageId: string
  result: PostRunCompleted
  timeline: Timeline | undefined
}) {
  const { post } = result
  let line
  if ((post.result === 'ATTACHED' || post.result === 'NEW_ISSUE') && post.issueId) {
    line = (
      <p className="break-words">
        {attachedResultText(findIssueTitle(timeline, post.issueId))}{' '}
        <Link to={issuePath(packageId, post.issueId)} className={LINK_CLASS}>
          {ISSUE_LINK_LABEL}
        </Link>
      </p>
    )
  } else if (post.result === 'HOLD') {
    line = (
      <p className="break-words">
        {HOLD_RESULT_TEXT}
        {post.holdReason && <span> ({holdReasonLabel(post.holdReason)})</span>}{' '}
        <Link to={holdsPath(packageId)} className={LINK_CLASS}>
          {HOLD_LINK_LABEL}
        </Link>
      </p>
    )
  } else {
    line = (
      <p>{post.result === 'NOT_GROUPED' ? NOT_GROUPED_RESULT_TEXT : UNPROCESSED_RESULT_TEXT}</p>
    )
  }
  return (
    <>
      {line}
      {post.reason && (
        <p className="break-words text-sub">
          {REASON_PREFIX}
          {post.reason}
        </p>
      )}
    </>
  )
}

function ResultBlock({
  packageId,
  state,
  timeline,
}: {
  packageId: string
  state: ReplayState
  timeline: Timeline | undefined
}) {
  const { target, result, message } = state
  return (
    <Callout tone="green" role="group" aria-label={RESULT_GROUP_LABEL} className="space-y-1">
      {result && 'post' in result && (
        <PostResultSummary packageId={packageId} result={result} timeline={timeline} />
      )}
      {target?.kind === 'PREP_CARD' && (
        <p>
          {PREP_CARD_RESULT_TEXT}{' '}
          <Link to={prepCardPath(packageId, target.updateId)} className={LINK_CLASS}>
            {PREP_CARD_LINK_LABEL}
          </Link>
        </p>
      )}
      {message && <p className="break-words">{message}</p>}
    </Callout>
  )
}

export function ProcessPanel({ packageId }: { packageId: string }) {
  const { state, playPost, registerReleaseNote, busy } = useReplay()
  const timeline = useTimeline(packageId)
  const rootRef = useRef<HTMLDivElement>(null)

  // 좁은 화면에서 재생을 시작하면 이 영역으로 스크롤한다
  useEffect(() => {
    if (state.runSeq === 0) return
    const wide = typeof window.matchMedia === 'function' && window.matchMedia(WIDE_QUERY).matches
    if (wide) return
    rootRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
  }, [state.runSeq])

  const { target, phase } = state
  if (!target || phase === 'idle') {
    return (
      <div ref={rootRef}>
        <p className="text-sm text-faint">{PROCESS_EMPTY_NOTE}</p>
      </div>
    )
  }

  const retry = () => {
    if (target.kind === 'POST') playPost(target.postId)
    else registerReleaseNote(target.updateId)
  }
  const waiting = phase === 'starting' || phase === 'running' ? state.plannedSteps.slice(state.steps.length) : []

  return (
    <div ref={rootRef} className="min-w-0 space-y-2">
      {state.label && <Badge tone="purple">{state.label}</Badge>}
      <TargetLine target={target} timeline={timeline.data} />
      <ol aria-label={STEPS_LIST_LABEL} aria-live="polite" className="space-y-1.5 text-sm">
        {state.steps.map((step, index) => (
          <ArrivedStep key={`${index}-${step.seq}`} step={step} />
        ))}
        {waiting.map((code, index) => (
          <li key={`planned-${state.steps.length + index}`} className="break-words text-faint">
            {state.steps.length + index + 1}. {stepName(code)}
          </li>
        ))}
      </ol>
      {busy && (
        <p role="status" className="text-sm text-accent">
          {RUNNING_NOTE}
        </p>
      )}
      {phase === 'completed' && <ResultBlock packageId={packageId} state={state} timeline={timeline.data} />}
      {(phase === 'failed' || phase === 'disconnected') && (
        <Callout tone="red" role="alert" className="space-y-2">
          <p className="break-words">{state.message}</p>
          <Button onClick={retry}>{RETRY_LABEL}</Button>
        </Callout>
      )}
    </div>
  )
}
