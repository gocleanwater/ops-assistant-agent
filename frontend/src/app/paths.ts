// 화면 경로 상수와 경로 만드는 함수. 화면 코드는 경로 문자열을 직접 쓰지 않고 여기서 가져간다.

export const ROOT_PATH = '/'

/** 라우트 표에 쓰는 패턴 (앱 아래는 상대 경로) */
export const APP_PATTERN = '/apps/:packageId'
export const ISSUE_SEGMENT = 'issues/:issueId'
export const HOLDS_SEGMENT = 'holds'
export const UNGROUPED_SEGMENT = 'ungrouped'
export const PREP_CARD_SEGMENT = 'updates/:updateId/prep-card'
export const BASIS_ISSUE_SEGMENT = 'basis-issues/:issueId'

/** 지금 열린 이슈를 알아내는 데 쓰는 전체 패턴 */
export const ISSUE_PATTERN = `${APP_PATTERN}/${ISSUE_SEGMENT}`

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

export function prepCardPath(packageId: string, updateId: string): string {
  return `${appPath(packageId)}/updates/${enc(updateId)}/prep-card`
}

export function basisIssuePath(packageId: string, issueId: string): string {
  return `${appPath(packageId)}/basis-issues/${enc(issueId)}`
}
