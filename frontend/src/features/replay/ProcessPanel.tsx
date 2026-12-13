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
import { PostSummaryLine } from '@/components/PostSummaryLine'
import { holdReasonLabel } from '@/lib/labels'
import { attachedResultText, stepName } from './constants'
import { replayMessage, useReplay, type ReplayState, type ReplayTarget } from './replayContext'
import { useT } from '@/i18n'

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
  const t = useT()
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
      <span className="font-medium">{t('replay.registerTargetLabel')}</span>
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

/** 도착한 단계 한 줄: 이름은 단계 코드로 사전에서 찾고(모르는 코드는 서버 label 그대로), summary는 서버가 준 그대로 */
function ArrivedStep({ step }: { step: StepCompleted }) {
  const t = useT()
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
      {step.seq}. {stepName(t, step.step, step.label)} —{' '}
      {skipped ? (
        <>
          <Badge>{t('replay.skippedNote')}</Badge>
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
  const t = useT()
  const { post } = result
  // applied: false인 재생은 서버가 글 없이(post: null) 끝낼 수 있다
  if (!post) return <p className="break-words">{t('replay.notAppliedResultText')}</p>
  let line
  if ((post.result === 'ATTACHED' || post.result === 'NEW_ISSUE') && post.issueId) {
    line = (
      <p className="break-words">
        {attachedResultText(t, findIssueTitle(timeline, post.issueId))}{' '}
        <Link to={issuePath(packageId, post.issueId)} className={LINK_CLASS}>
          {t('replay.issueLinkLabel')}
        </Link>
      </p>
    )
  } else if (post.result === 'HOLD') {
    line = (
      <p className="break-words">
        {t('replay.holdResultText')}
        {post.holdReason && <span> ({holdReasonLabel(t, post.holdReason)})</span>}{' '}
        <Link to={holdsPath(packageId)} className={LINK_CLASS}>
          {t('replay.holdLinkLabel')}
        </Link>
      </p>
    )
  } else {
    line = (
      <p>{post.result === 'NOT_GROUPED' ? t('replay.notGroupedResultText') : t('replay.unprocessedResultText')}</p>
    )
  }
  return (
    <>
      {line}
      <PostSummaryLine summary={post.summary} postLang={post.lang} />
      {post.reason && (
        <ClampedText
          text={post.reason}
          prefix={t('replay.reasonPrefix')}
          lines={3}
          moreLabel={t('replay.moreReason')}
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
  const t = useT()
  const { target, result } = state
  // 글 없이 끝난 재생은 결과 문장이 같은 내용을 말하므로 덧붙이는 문구를 되풀이하지 않는다
  const noPost = result !== null && 'post' in result && !result.post
  const message = noPost ? null : replayMessage(t, state)
  return (
    <Callout tone="gray" role="group" aria-label={t('replay.resultGroupLabel')} className="space-y-1">
      {result && 'post' in result && (
        <PostResultSummary packageId={packageId} result={result} timeline={timeline} />
      )}
      {target?.kind === 'PREP_CARD' && (
        <p>
          {t('replay.prepCardResultText')}{' '}
          <Link to={prepCardPath(packageId, target.updateId)} className={LINK_CLASS}>
            {t('replay.prepCardLinkLabel')}
          </Link>
        </p>
      )}
      {message && <p className="break-words">{message}</p>}
    </Callout>
  )
}

export function ProcessPanel({ packageId }: { packageId: string }) {
  const t = useT()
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
        <p className="text-sm text-faint">{t('replay.processEmptyNote')}</p>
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
        aria-label={t('replay.stepsListLabel')}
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
            {state.steps.length + index + 1}. {stepName(t, code)}
          </li>
        ))}
      </ol>
      {busy && (
        <p role="status" className="text-sm text-sub">
          {t('replay.runningNote')}
        </p>
      )}
      {phase === 'completed' && <ResultBlock packageId={packageId} state={state} timeline={timeline.data} />}
      {(phase === 'failed' || phase === 'disconnected') && (
        <Callout tone="red" role="alert" className="space-y-2">
          <p className="break-words">{replayMessage(t, state)}</p>
          <Button onClick={retry}>{t('replay.retryLabel')}</Button>
        </Callout>
      )}
    </div>
  )
}
