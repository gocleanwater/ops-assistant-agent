// 보류함·묶이지 않은 글·옮기기 창의 문구와 상수 (기능명세서 4.1, 5.3)

export const HOLDS_TITLE = '보류함'
export const HOLDS_DESCRIPTION = '에이전트가 유형이나 소속을 정하지 못해 사람에게 넘긴 글입니다.'
export const HOLDS_EMPTY = '보류 글이 없습니다.'
export const HOLDS_RIGHT_LABEL = '보류함 안내'
export const HOLDS_RIGHT_TEXT =
  "글의 '옮기기'로 이슈에 넣거나, 새 이슈로 빼거나, 버그 제보가 아니면 그 외로 닫을 수 있습니다."

export const UNGROUPED_TITLE = '긴급 높음(묶이지 않음)'
export const UNGROUPED_NOTE =
  '버그 증상이 없어 이슈로 묶지 않은 글 중 긴급도가 높은 글입니다. 계정·결제 문의 처리는 이번 범위 밖입니다.'
export const UNGROUPED_EMPTY = '묶이지 않은 긴급 높음 글이 없습니다.'
export const UNGROUPED_RIGHT_LABEL = '묶이지 않은 글 안내'
export const UNGROUPED_RIGHT_TEXT = '이 목록은 보기 전용입니다. 글을 옮기거나 닫을 수 없습니다.'

export const MOVE_BUTTON_LABEL = '옮기기'
export const MOVE_DIALOG_TITLE = '글 옮기기'
export const ISSUE_LIST_LABEL = '옮길 이슈'
export const ISSUE_LIST_EMPTY = '고를 수 있는 이슈가 없습니다.'
export const CURRENT_ISSUE_NOTE = '지금 이슈'
export const VISITOR_ISSUE_NOTE = '방문자가 만든 이슈'
export const EMPTY_ISSUE_NOTE = '글 없음'
export const NEW_ISSUE_LABEL = '새 이슈로 빼기'
export const NEW_ISSUE_TITLE_LABEL = '새 이슈 제목'
export const NEW_ISSUE_TITLE_HINT = '최대 60자'
export const NEW_ISSUE_TITLE_MISSING = '새 이슈 제목을 입력해 주세요.'
export const OTHER_LABEL = '그 외로 닫기'
export const OTHER_DESCRIPTION =
  '버그 제보가 아닌 글로 닫습니다. 처음으로 되돌리기 전에는 보류함에 돌아오지 않습니다.'
export const CONFIRM_LABEL = '확정'
export const CANCEL_LABEL = '취소'
export const SENDING_LABEL = '옮기는 중…'
export const MOVE_FAILED_MESSAGE = '옮기지 못했습니다. 잠시 뒤 다시 시도해 주세요.'
export const OPEN_ISSUE_LINK = '이슈 열기'

/** 새 이슈 제목 길이 한도 (04-api 1.3) */
export const NEW_ISSUE_TITLE_MAX = 60

export const MOVE_TARGET = {
  ISSUE: 'ISSUE',
  NEW_ISSUE: 'NEW_ISSUE',
  OTHER: 'OTHER',
} as const
