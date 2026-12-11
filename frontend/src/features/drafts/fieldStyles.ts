// 초안·결정 입력란의 모양 클래스. 컴포넌트 파일과 나눠 둔다(빠른 새로 고침 규칙).

/** 입력란: 흰 면 + 진한 테두리, 모서리 6px, 초점이 가면 파랑 테두리 (DESIGN 6.8) */
export const INPUT_CLASSES =
  'block w-full min-w-0 rounded-md border border-line-strong bg-surface px-3 py-2 text-sm leading-[1.6] text-ink transition-colors duration-100 focus:border-accent disabled:border-transparent disabled:bg-field disabled:text-sub'
/** 입력란 이름표: 12px 500 회색 */
export const FIELD_LABEL_CLASSES = 'block text-xs leading-[1.4] font-medium text-sub'
