// 재생 흐름과 처리 과정 영역의 문구 (02-functional-spec 5.2, 5.6, 04-api 1.6)

/** 재생 연결 끊김 (5.6). 서버의 run.failed message가 없을 때도 이 문구를 쓴다 */
export const RUN_DISCONNECTED_MESSAGE = '재생이 끊겼습니다. 다시 눌러 주세요.'
/** applied: false (1.6) */
export const ALREADY_APPLIED_NOTE = '이미 반영된 재생입니다. 건수는 바뀌지 않았습니다.'
/** 종료 이벤트 없이 끊겼지만 타임라인으로 반영을 확인함 (1.6 마지막 항목) */
export const DISCONNECTED_BUT_APPLIED_NOTE = '연결이 끊겼지만 결과는 반영됐습니다.'

export const RUNNING_NOTE = '재생 중…'
export const RETRY_LABEL = '다시 재생'
export const SKIPPED_NOTE = '건너뜀'
export const REGISTER_TARGET_LABEL = '릴리스 노트 등록'
export const HOLD_RESULT_TEXT = '보류함으로 보냈습니다'
export const HOLD_LINK_LABEL = '보류함 보기'
export const ISSUE_LINK_LABEL = '이슈 보기'
export const NOT_GROUPED_RESULT_TEXT = '이슈에 묶지 않았습니다'
export const UNPROCESSED_RESULT_TEXT = '처리하지 않은 글입니다'
/** run.completed에 글이 없을 때(post: null, applied: false) */
export const NOT_APPLIED_RESULT_TEXT = '이미 반영되었거나 되돌리기로 반영되지 않았습니다.'
export const PREP_CARD_RESULT_TEXT = '준비 카드를 만들었습니다'
export const PREP_CARD_LINK_LABEL = '준비 카드 보기'
export const REASON_PREFIX = '이유: '
export const RESULT_GROUP_LABEL = '재생 결과'
export const STEPS_LIST_LABEL = '처리 단계'

/** 붙인 이슈 결과 문장 */
export function attachedResultText(issueTitle: string): string {
  return `'${issueTitle}' 이슈에 붙였습니다`
}

/** 단계 코드 → 이름 (04-api 1.6의 표). 아직 도착하지 않은 예정 단계에만 쓴다 */
export const STEP_NAMES: Readonly<Record<string, string>> = {
  TYPE: '유형 판단',
  CANDIDATES: '후보 검색',
  GROUPING: '묶기 판단',
  ISSUE_UPDATE: '이슈 갱신',
  IMPACT: '영향 판단',
  READ_NOTE: '릴리스 노트 읽기',
  FIND_ISSUES: '지난 이슈 찾기',
  PICK_BASIS: '근거 고르기',
  BUILD_CARD: '카드 만들기',
}

/** 모르는 코드는 그대로 보여 준다 */
export function stepName(code: string): string {
  return STEP_NAMES[code] ?? code
}

/* 새 글 넣기 화면 */
export const REPLAY_TITLE = '새 글 넣기'
export const PENDING_REGION_LABEL = '새 글 넣기'
export const PROCESS_REGION_LABEL = '처리 과정'
export const PLAY_LABEL = '넣기'
export const REPLAY_LABEL = '다시 보기'
export const PROCESS_EMPTY_NOTE = '새 글을 넣으면 처리 과정이 여기에 쌓입니다.'
export const PENDING_EMPTY_NOTE = '넣을 글이 없습니다.'
