// 재생 흐름, 처리 과정 영역과 모두 넣기 진행 영역의 문구 만들기 (02-functional-spec 5.2, 5.6, 04-api 1.6). 문구 자체는 사전(@/i18n)에 있다.

import type { Timeline } from '@/api/types'
import type { MessageKey, Translate } from '@/i18n'
import type { BatchState } from './replayContext'

/** 수집함 화면이 두 칸이 되는 최소 폭(Tailwind lg). 이보다 좁으면 재생을 시작할 때 처리 과정 영역으로 스크롤한다 */
export const WIDE_QUERY = '(min-width: 1024px)'

/** 결과 줄의 글자 링크 모양 */
export const LINK_CLASS = 'font-medium text-accent underline underline-offset-2'

/** 타임라인에서 이슈 제목을 찾는다. 못 찾으면 이슈 ID 그대로 */
export function findIssueTitle(timeline: Timeline | undefined, issueId: string): string {
  if (!timeline) return issueId
  for (const update of timeline.updates) {
    const issue = update.issues.find((i) => i.id === issueId)
    if (issue) return issue.title
  }
  return timeline.unboundIssues.find((i) => i.id === issueId)?.title ?? issueId
}

/** 붙인 이슈 결과 문장 */
export function attachedResultText(t: Translate, issueTitle: string): string {
  return t('replay.attachedResult', { title: issueTitle })
}

/** 단계 코드 → 이름의 사전 키 (04-api 1.6의 표) */
export const STEP_NAME_KEYS: Readonly<Record<string, MessageKey>> = {
  TYPE: 'replay.step.TYPE',
  CANDIDATES: 'replay.step.CANDIDATES',
  GROUPING: 'replay.step.GROUPING',
  ISSUE_UPDATE: 'replay.step.ISSUE_UPDATE',
  IMPACT: 'replay.step.IMPACT',
  READ_NOTE: 'replay.step.READ_NOTE',
  FIND_ISSUES: 'replay.step.FIND_ISSUES',
  PICK_BASIS: 'replay.step.PICK_BASIS',
  BUILD_CARD: 'replay.step.BUILD_CARD',
}

/** 모르는 코드는 fallback(서버가 준 이름, 없으면 코드)을 그대로 보여 준다 */
export function stepName(t: Translate, code: string, fallback: string = code): string {
  return Object.hasOwn(STEP_NAME_KEYS, code) ? t(STEP_NAME_KEYS[code]) : fallback
}

/** 진행 영역의 알림 문구. 화면이 센 숫자는 넣지 않는다 */
export function batchStatusText(t: Translate, batch: BatchState): string {
  const running = batch.items.find((item) => item.status === 'running')
  const failed = batch.items.find((item) => item.status === 'failed')
  switch (batch.phase) {
    case 'running':
      return running ? t('replay.batchStatusRunning', { id: running.postId }) : ''
    case 'stopping':
      return t('replay.batchStatusStopping')
    case 'finished':
      return t('replay.batchStatusFinished')
    case 'stopped':
      return t('replay.batchStatusStopped')
    case 'failed':
      return t('replay.batchStatusFailed', { id: failed?.postId ?? '' })
    default:
      return ''
  }
}
