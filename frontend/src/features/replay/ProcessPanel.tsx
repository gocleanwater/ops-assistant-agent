// 처리 과정 영역 (02-functional-spec 5.2 맨 아래, SC-2 ①⑤). 새 글 넣기 화면(ReplayRoute)의 "처리 과정" 칸에 들어간다.

import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTimeline } from '@/api/hooks'
import type { PostRunCompleted, StepCompleted, Timeline } from '@/api/types'
import { holdsPath, issuePath, prepCardPath } from '@/app/paths'
import { Badge, ChannelBadge, SyntheticBadge } from '@/components/Badge'
import { Button } from '@/components/Button'
import { Callout } from '@/components/Callout'
import { ClampedText } from '@/components/Disclosure'
import { holdReasonLabel } from '@/lib/labels'
import {
  HOLD_LINK_LABEL,
  HOLD_RESULT_TEXT,
  ISSUE_LINK_LABEL,
  NOT_APPLIED_RESULT_TEXT,
  NOT_GROUPED_RESULT_TEXT,
  PROCESS_EMPTY_NOTE,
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

/** 새 글 넣기 화면이 두 칸이 되는 최소 폭(Tailwind lg). 이보다 좁으면 재생 시작 때 이 영역으로 스크롤한다 */
const WIDE_QUERY = '(min-width: 1024px)'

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
        <span lang={post?.lang} className="min-w-0 break-words">
          {post?.preview ?? target.postId}
        </span>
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

/**
 * 두 줄로 잘린(넘치는) 단계인지 잰다. 잘린 단계만 Tab으로 초점을 받게 해서 펼쳐 볼 수 있게 한다.
 * 마우스가 올라가 있거나 초점이 있어 펼쳐진 동안에는 재지 않는다(재면 "안 넘침"이 되어 초점을 잃는다).
 * ResizeObserver가 없는 환경(jsdom)에서는 처음 한 번만 잰다.
 */
function useClamped<T extends HTMLElement>() {
  const ref = useRef<T>(null)
  const [clamped, setClamped] = useState(false)
  useLayoutEffect(() => {
    const el = ref.current
    if (!el) return
    const measure = () => {
      if (el.matches(':hover, :focus')) return
      setClamped(el.scrollHeight > el.clientHeight)
    }
    measure()
    if (typeof ResizeObserver === 'undefined') return
    const observer = new ResizeObserver(measure)
    observer.observe(el)
    return () => observer.disconnect()
  }, [])
  return [ref, clamped] as const
}

/** 도착한 단계 한 줄: 서버 label·summary 그대로 */
function ArrivedStep({ step }: { step: StepCompleted }) {
  const failed = step.status === 'FAILED'
  const skipped = step.status === 'SKIPPED'
  const [ref, clamped] = useClamped<HTMLLIElement>()
  return (
    // 요약이 길면 두 줄까지만 보이고, 마우스를 올리거나 초점이 가면 전부 보인다 (DESIGN 8.2).
    // 잘리지 않은 단계는 Tab 정지점을 만들지 않는다
    <li
      ref={ref}
      tabIndex={clamped ? 0 : undefined}
      className={`line-clamp-2 rounded-md break-words tabular-nums hover:line-clamp-none focus:line-clamp-none ${failed ? 'font-medium text-danger' : 'text-ink'}`}
    >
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
  // applied: false인 재생은 서버가 글 없이(post: null) 끝낼 수 있다
  if (!post) return <p className="break-words">{NOT_APPLIED_RESULT_TEXT}</p>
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
        <ClampedText
          text={post.reason}
          prefix={REASON_PREFIX}
          lines={3}
          moreLabel="이유 더 보기"
          className="break-words text-sub"
        />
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
  const { target, result } = state
  // 글 없이 끝난 재생은 결과 문장이 같은 내용을 말하므로 덧붙이는 문구를 되풀이하지 않는다
  const noPost = result !== null && 'post' in result && !result.post
  const message = noPost ? null : state.message
  return (
    <Callout tone="gray" role="group" aria-label={RESULT_GROUP_LABEL} className="space-y-1">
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
      {state.label && <Badge tone="gray">{state.label}</Badge>}
      <TargetLine target={target} timeline={timeline.data} />
      <ol
        aria-label={STEPS_LIST_LABEL}
        aria-live="polite"
        className="space-y-2 border-l border-line-strong pl-4 text-sm leading-normal"
      >
        {state.steps.map((step, index) => (
          <ArrivedStep key={`${index}-${step.seq}`} step={step} />
        ))}
        {waiting.map((code, index) => (
          // 도착한 단계 바로 다음 하나가 지금 처리 중인 단계다
          <li
            key={`planned-${state.steps.length + index}`}
            aria-current={index === 0 ? 'step' : undefined}
            className={`break-words tabular-nums ${index === 0 ? 'font-medium text-ink' : 'text-faint'}`}
          >
            {state.steps.length + index + 1}. {stepName(code)}
          </li>
        ))}
      </ol>
      {busy && (
        <p role="status" className="text-sm text-sub">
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
