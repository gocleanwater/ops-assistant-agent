import type { ButtonHTMLAttributes } from 'react'

/**
 * primary: 파랑 면 + 흰 글자 (한 구역에서 가장 중요한 동작 하나)
 * secondary: 흰 면 + 진한 테두리 (기본값)
 * danger: 흰 면 + 빨강 글자·테두리 ("반려", "되돌리기")
 * ghost: 면·테두리 없는 글자 버튼 (기본 글자색)
 * link: 면·테두리 없는 파랑 글자 버튼 (빠진 정보의 숫자, 조항 번호 등)
 */
export type ButtonVariant = 'primary' | 'secondary' | 'danger' | 'ghost' | 'link'

/** md: 32px(좁은 화면 36px), sm: 왼쪽 단 행 안의 28px(좁은 화면 36px) */
export type ButtonSize = 'md' | 'sm'

const VARIANT_CLASSES: Record<ButtonVariant, string> = {
  primary: 'border-accent bg-accent text-on-accent hover:border-accent-hover hover:bg-accent-hover',
  secondary: 'border-line-strong bg-bg text-ink hover:bg-hover',
  danger: 'border-danger bg-bg text-danger hover:bg-tag-red-bg',
  ghost: 'border-transparent bg-transparent text-ink hover:bg-hover',
  link: 'border-transparent bg-transparent text-accent hover:bg-hover',
}

const SIZE_CLASSES: Record<ButtonSize, string> = {
  md: 'min-h-9 xl:min-h-8',
  sm: 'min-h-9 xl:min-h-7',
}

export function Button({
  variant = 'secondary',
  size = 'md',
  className = '',
  type = 'button',
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: ButtonVariant; size?: ButtonSize }) {
  const pad = variant === 'ghost' || variant === 'link' ? 'px-1.5' : 'px-3'
  return (
    <button
      type={type}
      className={`inline-flex items-center justify-center gap-1 rounded border text-sm leading-[1.5] font-medium transition-colors duration-100 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-accent disabled:cursor-not-allowed disabled:opacity-40 ${pad} ${SIZE_CLASSES[size]} ${VARIANT_CLASSES[variant]} ${className}`}
      {...rest}
    />
  )
}
