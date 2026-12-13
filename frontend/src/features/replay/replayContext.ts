import { createContext, useContext } from 'react'
import type { MessageKey, Translate } from '@/i18n'
import type { PostRunCompleted, PrepCardRunCompleted, StepCompleted } from '@/api/types'

/** 지금 재생하는 대상: 재생 대기 글 하나 또는 예정 업데이트의 릴리스 노트 등록 */
export type ReplayTarget =
  | { kind: 'POST'; postId: string }
  | { kind: 'PREP_CARD'; updateId: string }

export type ReplayPhase = 'idle' | 'starting' | 'running' | 'completed' | 'failed' | 'disconnected'

export interface ReplayState {
  target: ReplayTarget | null
  phase: ReplayPhase
  /** 서버가 준 run.started의 label 그대로 */
  label: string | null
  /** run.started의 단계 코드 목록 */
  plannedSteps: string[]
  /** 도착한 순서 그대로 */
  steps: StepCompleted[]
  /** 종료 이벤트로 받은 결과. 끊긴 뒤 타임라인으로 반영을 확인한 경우는 null */
  result: PostRunCompleted | PrepCardRunCompleted | null
  /** 결과에 덧붙이거나 실패·끊김에 보여 줄 문구 가운데 서버가 준 것(받은 그대로 보인다) */
  message: string | null
  /** 같은 자리에 보일 문구 가운데 화면이 정한 것의 사전 키. 화면 언어로 꺼내 보인다 */
  messageKey: MessageKey | null
  /** 재생을 시작할 때마다 1씩 는다. 좁은 화면에서 처리 과정 영역으로 스크롤하는 데 쓴다 */
  runSeq: number
}

export interface ReplayContextValue {
  state: ReplayState
  /** starting 또는 running. 이때는 모든 넣기·다시 보기·릴리스 노트 등록 버튼을 잠근다 */
  busy: boolean
  playPost: (postId: string) => void
  registerReleaseNote: (updateId: string) => void
  /** 구독을 해제하고 처리 과정 영역을 비운다 */
  dismiss: () => void
}

export const IDLE_REPLAY_STATE: ReplayState = {
  target: null,
  phase: 'idle',
  label: null,
  plannedSteps: [],
  steps: [],
  result: null,
  message: null,
  messageKey: null,
  runSeq: 0,
}

/** 결과·실패 자리에 보일 문구: 화면이 정한 문구(사전 키)가 있으면 화면 언어로, 아니면 서버 문구 그대로 */
export function replayMessage(t: Translate, state: ReplayState): string | null {
  return state.messageKey ? t(state.messageKey) : state.message
}

export function isBusyPhase(phase: ReplayPhase): boolean {
  return phase === 'starting' || phase === 'running'
}

export const ReplayContext = createContext<ReplayContextValue | null>(null)

export function useReplay(): ReplayContextValue {
  const value = useContext(ReplayContext)
  if (!value) throw new Error('useReplay는 ReplayProvider 안에서만 쓸 수 있습니다')
  return value
}
