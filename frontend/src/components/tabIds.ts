// Tabs와 TabPanel을 잇는 id 규칙. 컴포넌트 파일과 나눠 둔다(빠른 새로 고침 규칙).

/** 탭과 탭 패널을 잇는 id */
export function tabId(idBase: string, id: string): string {
  return `${idBase}-tab-${id}`
}
export function tabPanelId(idBase: string, id: string): string {
  return `${idBase}-panel-${id}`
}

/**
 * 경로식 탭을 화살표 키로 옮길 때 navigate의 state에 넣는 이름.
 * 값은 초점을 둘 탭의 id다. AppShell은 화면이 바뀌어도 이 값이 있으면 화면 제목 대신 그 탭에 초점을 둔다.
 */
export const KEEP_FOCUS_STATE = 'keepFocusId'
export type KeepFocusState = { [KEEP_FOCUS_STATE]?: string }
