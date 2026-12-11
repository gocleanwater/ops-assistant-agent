// 화면 경로 상수와 경로 만드는 함수. 화면 코드는 경로 문자열을 직접 쓰지 않고 여기서 가져간다.

export const ROOT_PATH = '/'

/** 라우트 표에 쓰는 패턴 (앱 아래는 상대 경로) */
export const APP_PATTERN = '/apps/:packageId'
export const ISSUE_SEGMENT = 'issues/:issueId'
export const HOLDS_SEGMENT = 'holds'
export const UNGROUPED_SEGMENT = 'ungrouped'
/** 묶지 않은 글 전부. 가짜 응답 모드에서만 있는 화면이다(ApiClient.getNotGrouped) */
export const NOT_GROUPED_SEGMENT = 'not-grouped'
export const PREP_CARD_SEGMENT = 'updates/:updateId/prep-card'
export const BASIS_ISSUE_SEGMENT = 'basis-issues/:issueId'
export const PREP_CARDS_SEGMENT = 'prep-cards'
export const REPLAY_SEGMENT = 'replay'

const enc = encodeURIComponent

export function appPath(packageId: string): string {
  return `/apps/${enc(packageId)}`
}

export function issuePath(packageId: string, issueId: string): string {
  return `${appPath(packageId)}/issues/${enc(issueId)}`
}

export function holdsPath(packageId: string): string {
  return `${appPath(packageId)}/${HOLDS_SEGMENT}`
}

export function ungroupedPath(packageId: string): string {
  return `${appPath(packageId)}/${UNGROUPED_SEGMENT}`
}

export function notGroupedPath(packageId: string): string {
  return `${appPath(packageId)}/${NOT_GROUPED_SEGMENT}`
}

export function prepCardPath(packageId: string, updateId: string): string {
  return `${appPath(packageId)}/updates/${enc(updateId)}/prep-card`
}

export function basisIssuePath(packageId: string, issueId: string): string {
  return `${appPath(packageId)}/basis-issues/${enc(issueId)}`
}

/** 준비 카드 목록 화면(예정 업데이트마다 한 행) */
export function prepCardsPath(packageId: string): string {
  return `${appPath(packageId)}/${PREP_CARDS_SEGMENT}`
}

/** 새 글 넣기 화면(넣을 글 목록 + 처리 과정) */
export function replayPath(packageId: string): string {
  return `${appPath(packageId)}/${REPLAY_SEGMENT}`
}
