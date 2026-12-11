// 이슈 상세 화면에서만 쓰는 문구와 상수. 공통 문구는 @/lib/labels에 있다.

export const ISSUE_NOT_FOUND = '이 이슈를 찾을 수 없습니다.'
export const NO_INTERPRETATION = '해석 없음(정정으로 만든 이슈)'
/** 고정 이슈에서 값이 빈 구역의 중립 문구(문서에 정한 문구 없음) */
export const NO_SUMMARY = '요약 없음'
export const NO_ACTIONS = '다음 할 일 없음'
export const NO_RELATED_ITEM = '관련 가능성 항목 없음'
export const NO_MISSING_INFO = '빠진 정보 없음'
export const EVIDENCE_INSUFFICIENT = '근거 부족'
export const ESTIMATED_COMPARE_NOTE = '추정 출시일 기준 비교'
export const NO_POSTS = '묶인 글이 없습니다.'
export const POSTS_LOADING = '불러오는 중'
export const SHOW_ALL = '전체 보기'
export const MISSING_PARAM = 'missing'
/** 묶인 글 한 쪽의 건수 (02-functional-spec 5.3 7번, 04-api 0.1 최대 20) */
export const POST_PAGE_SIZE = 20

export const SECTION_SUMMARY = '요약'
export const SECTION_IMPACT = '업데이트 영향'
export const SECTION_COUNTS = '건수'
export const SECTION_MISSING = '빠진 정보'
export const SECTION_ACTIONS = '다음 할 일'
export const SECTION_POSTS = '묶인 글'

export const URGENCY_PREFIX = '긴급도'
export const DONE_TEXT = '완료'
export const NOT_DONE_TEXT = '미완료'

export function boundPostsTitle(total: number): string {
  return `묶인 글 ${total}건`
}

export function filterNotice(label: string): string {
  return `'${label}' 미확인 글만 보는 중`
}

export function relatedItemText(title: string): string {
  return `관련 가능성: ${title}`
}

export function overlapsText(items: { label: string; shortDate: string }[]): string {
  return `기간 겹침: ${items.map((i) => `${i.label}(${i.shortDate})`).join(', ')}`
}

export function missingInfoText(label: string, required: number): string {
  // 받침에 따른 조사 계산을 피하려고 "이(가)"로 고정한다.
  return `${label}이(가) 필요한 제보 ${required}건 중 `
}

export function channelCountsText(review: number, inquiry: number): string {
  return `실제 리뷰 ${review}건 · 가상 문의 ${inquiry}건`
}

export function clauseButtonLabel(number: string): string {
  return `조항 ${number} 원문 보기`
}

export function missingButtonLabel(label: string, missing: number): string {
  return `${label} 미확인 글 ${missing}건만 보기`
}
