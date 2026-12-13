// 재생 흐름 (04-api 1.5 register, 1.6, 02-functional-spec 4.5). 한 번에 재생 하나만 한다.
// 종료 이벤트 없이 끊기면 타임라인을 새로 불러와 반영 여부를 정하고, 자동으로 다시 연결하지 않는다.

import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { isApiError } from '@/api/client'
import {
  fetchTimeline,
  invalidateAfterIssuesChanged,
  invalidateAfterPrepCardRegistered,
  invalidateAfterUnknownIssuesChanged,
  playPendingPost,
  registerReleaseNote as requestRegisterReleaseNote,
  subscribeRun,
  useTimeline,
} from '@/api/hooks'
import type { RunCompleted, Timeline } from '@/api/types'
import type { MessageKey } from '@/i18n'
import { prepCardPath, replayPath } from '@/app/paths'
import {
  IDLE_REPLAY_STATE,
  ReplayContext,
  isBusyPhase,
  type ReplayContextValue,
  type ReplayState,
  type ReplayTarget,
} from './replayContext'
import { isClientMadeError } from '@/lib/errorText'

/** 타임라인에서 그 대상이 이 방문자에게 반영됐는지. 대상을 못 찾으면 null */
function appliedInTimeline(timeline: Timeline | undefined, target: ReplayTarget | null): boolean | null {
  if (!timeline || !target) return null
  if (target.kind === 'POST') {
    const post = timeline.pendingPosts.find((p) => p.id === target.postId)
    return post ? post.played : null
  }
  const update = timeline.updates.find((u) => u.id === target.updateId)
  return update ? update.releaseNoteRegistered === true : null
}

/** 재생 요청 실패: 서버 문구가 있으면 그대로, 없으면 화면이 정한 문구의 사전 키 */
function requestErrorPatch(error: unknown): Pick<ReplayState, 'message' | 'messageKey'> {
  if (isApiError(error) && isClientMadeError(error)) return { message: null, messageKey: 'error.loadFailedMessage' }
  if (isApiError(error) && error.message) return { message: error.message, messageKey: null }
  return { message: null, messageKey: 'replay.runDisconnectedMessage' }
}

export function ReplayProvider({ packageId, children }: { packageId: string; children: ReactNode }) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const [state, setState] = useState<ReplayState>(IDLE_REPLAY_STATE)

  // 등록 재생이 끝났을 때 사용자가 아직 처리 과정을 보던 화면(새 글 넣기)에 있을 때만 준비 카드로 옮긴다.
  // 그 사이 다른 화면으로 갔으면(예: 초안을 고치는 중) 옮기지 않고 데이터만 새로 불러온다.
  const { pathname } = useLocation()
  const pathnameRef = useRef(pathname)
  useEffect(() => {
    pathnameRef.current = pathname
  }, [pathname])
  const openPrepCardIfWatching = useCallback(
    (updateId: string) => {
      if (pathnameRef.current === replayPath(packageId)) navigate(prepCardPath(packageId, updateId))
    },
    [navigate, packageId],
  )

  /** 재생마다 새 값. 값이 바뀐 뒤 도착한 이벤트·응답은 버린다 */
  const tokenRef = useRef(0)
  const stopRef = useRef<(() => void) | null>(null)
  /** 버튼 연타를 렌더 전에 막는 즉시 잠금 */
  const busyRef = useRef(false)

  /** 듣던 스트림을 닫고, 늦게 오는 이벤트를 모두 버리게 한다 */
  const cancel = useCallback(() => {
    tokenRef.current += 1
    busyRef.current = false
    const stop = stopRef.current
    stopRef.current = null
    stop?.()
  }, [])

  // 앱이 바뀌면 이전 앱의 재생은 버린다(렌더 중 이전 값 비교, React 권장 방식)
  const [statePackageId, setStatePackageId] = useState(packageId)
  if (statePackageId !== packageId) {
    setStatePackageId(packageId)
    setState(IDLE_REPLAY_STATE)
  }
  // 앱이 바뀌거나 Provider가 사라지면 구독을 해제한다. 해제 뒤에는 상태를 바꾸지 않는다.
  useEffect(() => cancel, [packageId, cancel])

  const update = useCallback((token: number, change: (s: ReplayState) => ReplayState) => {
    if (token === tokenRef.current) setState(change)
  }, [])

  const finish = useCallback(
    (token: number, patch: Partial<ReplayState>) => {
      if (token !== tokenRef.current) return
      busyRef.current = false
      stopRef.current = null
      setState((s) => ({ ...s, ...patch }))
    },
    [],
  )

  /** 즉시 잠그고 처음부터 시작한다(이전 단계 목록을 비운다). 이미 재생 중이면 null */
  const begin = useCallback(
    (target: ReplayTarget): number | null => {
      if (busyRef.current) return null
      cancel()
      busyRef.current = true
      const token = tokenRef.current
      setState({ ...IDLE_REPLAY_STATE, target, phase: 'starting', runSeq: token })
      return token
    },
    [cancel],
  )

  /** 종료 이벤트 없이 끊김: 타임라인을 새로 불러와 반영 여부로 결과를 정한다 (1.6 마지막 항목) */
  const handleDisconnected = useCallback(
    async (token: number, target: ReplayTarget) => {
      let applied = false
      try {
        const timeline = await fetchTimeline(queryClient, packageId)
        applied = appliedInTimeline(timeline, target) === true
      } catch {
        applied = false
      }
      if (token !== tokenRef.current) return
      if (!applied) {
        finish(token, { phase: 'disconnected', messageKey: 'replay.runDisconnectedMessage' })
        return
      }
      if (target.kind === 'POST') {
        // 어느 이슈에 붙었는지 모르므로 넓게 다시 불러온다
        await invalidateAfterUnknownIssuesChanged(queryClient, packageId)
        finish(token, { phase: 'completed', messageKey: 'replay.disconnectedButAppliedNote' })
        return
      }
      await invalidateAfterPrepCardRegistered(queryClient, packageId, target.updateId)
      if (token !== tokenRef.current) return
      finish(token, { phase: 'completed', messageKey: 'replay.disconnectedButAppliedNote' })
      openPrepCardIfWatching(target.updateId)
    },
    [finish, openPrepCardIfWatching, packageId, queryClient],
  )

  const handleCompleted = useCallback(
    async (token: number, target: ReplayTarget, event: RunCompleted) => {
      const note: MessageKey | null = event.applied ? null : 'replay.alreadyAppliedNote'
      if ('post' in event) {
        await invalidateAfterIssuesChanged(queryClient, packageId, event.affectedIssueIds)
        finish(token, { phase: 'completed', result: event, messageKey: note })
        return
      }
      if (target.kind !== 'PREP_CARD') {
        finish(token, { phase: 'completed', result: event, messageKey: note })
        return
      }
      await invalidateAfterPrepCardRegistered(queryClient, packageId, target.updateId)
      if (token !== tokenRef.current) return
      finish(token, { phase: 'completed', result: event, messageKey: note })
      openPrepCardIfWatching(target.updateId)
    },
    [finish, openPrepCardIfWatching, packageId, queryClient],
  )

  /** runId를 받은 뒤 스트림을 듣는다 */
  const listen = useCallback(
    (token: number, target: ReplayTarget, runId: string) => {
      update(token, (s) => ({ ...s, phase: 'running' }))
      const stop = subscribeRun(runId, {
        onStarted: (event) =>
          update(token, (s) => ({ ...s, label: event.label, plannedSteps: event.steps })),
        onStep: (event) => update(token, (s) => ({ ...s, steps: [...s.steps, event] })),
        onCompleted: (event) => void handleCompleted(token, target, event),
        onFailed: (event) =>
          finish(
            token,
            event.message
              ? { phase: 'failed', message: event.message }
              : { phase: 'failed', messageKey: 'replay.runDisconnectedMessage' },
          ),
        onDisconnected: () => void handleDisconnected(token, target),
      })
      // 듣는 사이 버려졌거나 이미 끝났으면 바로 닫는다
      if (token === tokenRef.current && busyRef.current) stopRef.current = stop
      else stop()
    },
    [finish, handleCompleted, handleDisconnected, update],
  )

  const playPost = useCallback(
    (postId: string) => {
      const target: ReplayTarget = { kind: 'POST', postId }
      const token = begin(target)
      if (token === null) return
      playPendingPost(postId).then(
        (response) => {
          if (token === tokenRef.current) listen(token, target, response.runId)
        },
        (error: unknown) => finish(token, { phase: 'failed', ...requestErrorPatch(error) }),
      )
    },
    [begin, finish, listen],
  )

  const registerReleaseNote = useCallback(
    (updateId: string) => {
      const target: ReplayTarget = { kind: 'PREP_CARD', updateId }
      const token = begin(target)
      if (token === null) return
      requestRegisterReleaseNote(updateId).then(
        (response) => {
          if (token === tokenRef.current) listen(token, target, response.runId)
        },
        (error: unknown) => finish(token, { phase: 'failed', ...requestErrorPatch(error) }),
      )
    },
    [begin, finish, listen],
  )

  const dismiss = useCallback(() => {
    cancel()
    setState(IDLE_REPLAY_STATE)
  }, [cancel])

  // "처음으로 되돌리기" 뒤: 끝난 재생의 반영(played / releaseNoteRegistered)이 false로 돌아오면 영역을 비운다
  const timeline = useTimeline(packageId)
  const appliedNow = appliedInTimeline(timeline.data, state.target)
  const confirmedRef = useRef(false)
  useEffect(() => {
    if (state.phase !== 'completed') {
      confirmedRef.current = false
      return
    }
    if (appliedNow === true) confirmedRef.current = true
    else if (appliedNow === false && confirmedRef.current) dismiss()
  }, [appliedNow, dismiss, state.phase])

  const value = useMemo<ReplayContextValue>(
    () => ({
      state,
      busy: isBusyPhase(state.phase),
      playPost,
      registerReleaseNote,
      dismiss,
    }),
    [dismiss, playPost, registerReleaseNote, state],
  )

  return <ReplayContext.Provider value={value}>{children}</ReplayContext.Provider>
}
