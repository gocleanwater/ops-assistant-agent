// 이슈 상세 초안 탭(초안과 승인)의 화면 문구. 근거: 02-functional-spec 4.2·4.4·5.5, 04-api 1.4
// 공통 이름(상태, 종류, 심각도 등)은 '@/lib/labels'를 쓰고, 여기에는 이 패널에만 쓰는 문구만 둔다.

/* 초안이 없을 때 */
export const NO_DRAFTS = '초안 없음'
export const NO_DRAFTS_VISITOR = '초안 없음(방문자가 만든 이슈)'

/* 칸 묶음 */
export const LOCKED_FIELDS_NOTE = '자동으로 채워지는 칸'
export const EDITABLE_FIELDS_NOTE = '고칠 수 있는 칸'

/** 티켓 초안의 칸 이름 (FR-30 아홉 칸 + 심각도 근거) */
export const TICKET_FIELD_LABELS = {
  title: '제목',
  symptom: '증상',
  reproHints: '재현 단서',
  affectedVersions: '영향 버전',
  beforeAfter: '전후 건수',
  representativePosts: '대표 글',
  relatedChangeItem: '관련 가능성이 있는 업데이트 항목',
  severity: '심각도 제안',
  severityReason: '심각도 근거',
  clauses: '근거 조항',
} as const

/** 확인 질문 초안의 칸 이름 */
export const QUESTION_FIELD_LABELS = {
  body: '본문',
  missingSummary: '빠진 정보 요약',
  clauses: '근거 조항',
} as const

/** 티켓에서 고칠 수 있는 칸의 순서 (기록 본문을 보여 줄 때도 이 순서) */
export const TICKET_EDITABLE_KEYS = [
  'title',
  'symptom',
  'reproHints',
  'severity',
  'severityReason',
] as const

export const QUESTION_EDITABLE_KEYS = ['body'] as const

/** 심각도 제안 선택지. 긴급도(긴급 높음/보통/낮음)와는 다른 값이다. */
export const SEVERITY_OPTIONS: readonly { value: string; label: string }[] = [
  { value: 'HIGH', label: '높음' },
  { value: 'MEDIUM', label: '중간' },
  { value: 'LOW', label: '낮음' },
]

/* 값이 없을 때 */
export const NO_RELATED_CHANGE = '연결한 항목 없음'
export const NO_REPRESENTATIVE_POSTS = '대표 글 없음'
export const NO_MISSING_INFO = '빠진 정보 없음'
export const NO_CLAUSES = '근거 조항 없음'
export const NO_AFFECTED_VERSIONS = '영향 버전 없음'

/* 결정 버튼 */
export const APPROVE_LABEL = '승인'
export const APPROVE_EDITED_LABEL = '수정 후 승인'
export const REJECT_LABEL = '반려'
export const REJECT_CONFIRM_LABEL = '반려 확정'
export const CANCEL_LABEL = '취소'
export const SENDING_LABEL = '보내는 중…'

/* 반려 입력 */
export const OTHER_REJECT_CODE = 'OTHER'
export const REJECT_REASON_FIELD = '반려 사유'
export const REJECT_REASON_PLACEHOLDER = '사유를 고르세요'
export const REJECT_TEXT_FIELD = '기타 사유'
export const REJECT_REASON_MISSING = '반려 사유를 골라 주세요.'
export const REJECT_TEXT_MISSING = '기타 사유를 적어 주세요.'

/* 결정 실패 안내 */
export const COUNTS_CHANGED_CODE = 'COUNTS_CHANGED'
export const ALREADY_DECIDED_CODE = 'ALREADY_DECIDED'
export const COUNTS_CHANGED_MESSAGE = '건수가 바뀌었습니다. 다시 확인해 주세요'
export const ALREADY_DECIDED_MESSAGE = '이미 승인된 초안입니다.'

/* 승인·반려 기록 */
export const APPROVED_PLAIN = '승인'
export const APPROVED_EDITED = '수정 후 승인'
export const REJECTED_TITLE = '반려됨'
export const DECIDED_AT_LABEL = '승인 시각'
export const REJECTED_AT_LABEL = '반려 시각'
export const RECORDED_BODY_LABEL = '기록된 본문'
export const COUNTS_AT_DECISION_LABEL = '승인 당시 건수'
export const AT_DECISION_VS_NOW_LABEL = '승인 당시 / 현재'
export const REJECT_REASON_RECORD_LABEL = '반려 사유'

/* 고정 칸 문구 */
export const BASE_UPDATE_PREFIX = '기준 업데이트'
export const BASE_DATE_PREFIX = '기준일'

export function affectedVersionLine(version: string, count: number): string {
  return `${version} · ${count}건`
}

export function missingSummaryLine(label: string, required: number, missing: number): string {
  return `${label}: 필요한 제보 ${required}건 중 ${missing}건 미확인`
}

export function inquiryChangeLine(atDecision: number, now: number): string {
  return `가상 문의 승인 당시 ${atDecision}건 · 현재 ${now}건`
}

/** 음수는 유니코드 빼기 기호(−)로 적는다 */
export function postChangeLine(diff: number): string {
  const sign = diff > 0 ? '+' : '−'
  return `승인 뒤 변경: 제보 ${sign}${Math.abs(diff)}건`
}
