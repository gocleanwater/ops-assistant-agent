// 처리 과정 영역 (02-functional-spec 5.2 맨 아래, SC-2 ①⑤). TimelinePanel의 "처리 과정" section 안에 들어간다.

import { useEffect, useRef } from 'react'
import { Link } from 'react-router-dom'
import { useTimeline } from '@/api/hooks'
import type { PostRunCompleted, StepCompleted, Timeline } from '@/api/types'
import { holdsPath, issuePath, prepCardPath } from '@/app/paths'
import { Badge, ChannelBadge, SyntheticBadge } from '@/components/Badge'
import { Button } from '@/components/Button'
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

const LINK_CLASS = 'font-medium text-indigo-700 underline'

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
      <div className="flex flex-wrap items-center gap-1 text-sm text-gray-800">
        {post && <ChannelBadge post={post} />}
        <span className="min-w-0 break-words">{post?.preview ?? target.postId}</span>
      </div>
    )
  }
  const update = timeline?.updates.find((u) => u.id === target.updateId)
  return (
    <div className="flex flex-wrap items-center gap-1 text-sm text-gray-800">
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
    <li className={`break-words ${failed ? 'font-medium text-red-700' : 'text-gray-900'}`}>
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
        <p className="break-words text-gray-700">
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
    <div role="group" aria-label={RESULT_GROUP_LABEL} className="space-y-1 rounded-md bg-gray-50 p-2 text-sm">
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
      {message && <p className="break-words text-gray-700">{message}</p>}
    </div>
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
        <p className="text-sm text-gray-500">{PROCESS_EMPTY_NOTE}</p>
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
      {state.label && <Badge tone="info">{state.label}</Badge>}
      <TargetLine target={target} timeline={timeline.data} />
      <ol aria-label={STEPS_LIST_LABEL} aria-live="polite" className="space-y-1 text-sm">
        {state.steps.map((step, index) => (
          <ArrivedStep key={`${index}-${step.seq}`} step={step} />
        ))}
        {waiting.map((code, index) => (
          <li key={`planned-${state.steps.length + index}`} className="break-words text-gray-400">
            {state.steps.length + index + 1}. {stepName(code)}
          </li>
        ))}
      </ol>
      {busy && (
        <p role="status" className="text-sm text-indigo-700">
          {RUNNING_NOTE}
        </p>
      )}
      {phase === 'completed' && <ResultBlock packageId={packageId} state={state} timeline={timeline.data} />}
      {(phase === 'failed' || phase === 'disconnected') && (
        <div role="alert" className="space-y-2 rounded-md border border-red-200 bg-red-50 p-2 text-sm text-red-800">
          <p className="break-words">{state.message}</p>
          <Button onClick={retry}>{RETRY_LABEL}</Button>
        </div>
      )}
    </div>
  )
}
