import type { ButtonHTMLAttributes, Ref } from 'react'
import { buttonClasses, type ButtonSize, type ButtonVariant } from './buttonStyles'

export type { ButtonSize, ButtonVariant }

/** 버튼. 모양은 buttonStyles.ts의 표를 따른다 (DESIGN 6장) */
export function Button({
  variant = 'secondary',
  size = 'md',
  className = '',
  type = 'button',
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: ButtonVariant
  size?: ButtonSize
  ref?: Ref<HTMLButtonElement>
}) {
  return <button type={type} className={`${buttonClasses(variant, size)} ${className}`} {...rest} />
}
