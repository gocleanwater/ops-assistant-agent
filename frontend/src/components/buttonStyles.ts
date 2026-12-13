// 버튼 모양 클래스. 링크(<Link>)를 버튼 모양으로 그릴 때도 buttonClasses를 쓴다.

/**
 * primary: 먹색 면 + 흰 글자 (한 화면·한 구역에서 가장 중요한 동작 하나)
 * secondary: 흰 면 + 진한 테두리 (기본값)
 * danger: 흰 면 + 빨강 글자·테두리 ("반려", "되돌리기")
 * ghost: 면·테두리 없는 글자 버튼 (기본 글자색)
 * link: 면·테두리 없는 파랑 글자 버튼 (빠진 정보의 숫자, 조항 번호 등)
 * 파랑 면 버튼은 두지 않는다. 파랑은 링크와 초점 테두리에만 쓴다 (DESIGN 2장).
 */
export type ButtonVariant = 'primary' | 'secondary' | 'danger' | 'ghost' | 'link'

/** md: 32px(좁은 화면 36px), sm: 행 안의 28px(좁은 화면 36px) */
export type ButtonSize = 'md' | 'sm'

export const BUTTON_VARIANT_CLASSES: Record<ButtonVariant, string> = {
  primary:
    'border-primary bg-primary text-on-primary hover:border-primary-hover hover:bg-primary-hover',
  secondary: 'border-line-strong bg-surface text-ink hover:bg-hover',
  danger: 'border-danger bg-surface text-danger hover:bg-tag-red-bg',
  ghost: 'border-transparent bg-transparent text-ink hover:bg-hover',
  link: 'border-transparent bg-transparent text-accent hover:bg-hover',
}

const SIZE_CLASSES: Record<ButtonSize, string> = {
  md: 'min-h-9 lg:min-h-8',
  sm: 'min-h-9 lg:min-h-7',
}

/** 링크(<Link>)를 버튼 모양으로 그릴 때도 같은 모양을 쓰도록 클래스를 만든다 */
export function buttonClasses(variant: ButtonVariant = 'secondary', size: ButtonSize = 'md'): string {
  const pad = variant === 'ghost' || variant === 'link' ? 'px-1.5' : 'px-3'
  return `inline-flex items-center justify-center gap-1 rounded-md border text-sm leading-[1.5] font-medium transition-colors duration-100 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-accent disabled:cursor-not-allowed disabled:opacity-40 ${pad} ${SIZE_CLASSES[size]} ${BUTTON_VARIANT_CLASSES[variant]}`
}

