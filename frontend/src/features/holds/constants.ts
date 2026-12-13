// 보류함·묶이지 않은 글·옮기기 창의 상수 (기능명세서 4.1, 5.3). 문구는 사전(@/i18n)의 holds.* 키에 있다.

/** 새 이슈 제목 길이 한도 (04-api 1.3) */
export const NEW_ISSUE_TITLE_MAX = 60

export const MOVE_TARGET = {
  ISSUE: 'ISSUE',
  NEW_ISSUE: 'NEW_ISSUE',
  OTHER: 'OTHER',
} as const
