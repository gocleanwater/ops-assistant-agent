// 재생 흐름과 처리 과정 영역의 문구 만들기 (02-functional-spec 5.2, 5.6, 04-api 1.6). 문구 자체는 사전(@/i18n)에 있다.

import type { MessageKey, Translate } from '@/i18n'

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
