import { useEffect, useId, useRef, type KeyboardEvent as ReactKeyboardEvent, type ReactNode } from 'react'
import { useT } from '@/i18n'

/** 창 안에서 Tab으로 갈 수 있는 요소 */
const FOCUSABLE_SELECTOR = [
  'a[href]',
  'button:not([disabled])',
  'input:not([disabled])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  '[tabindex]:not([tabindex="-1"])',
].join(',')

function focusableIn(container: HTMLElement): HTMLElement[] {
  return [...container.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR)]
}

/**
 * Esc와 바깥 누르기로 닫힌다. 휴대폰에서는 화면 폭에 맞춘다.
 * 열리면 초점을 창으로 옮기고, Tab은 창 안에서만 돌며, 닫히면 열기 전 요소로 초점을 돌려준다.
 * dismissible이 false면(예: 요청 중) Esc·바깥 누르기·닫기 버튼으로 닫히지 않는다.
 */
export function Modal({
  title,
  open,
  onClose,
  dismissible = true,
  children,
}: {
  title: string
  open: boolean
  onClose: () => void
  dismissible?: boolean
  children: ReactNode
}) {
  const t = useT()
  const titleId = useId()
  const dialogRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!open || !dismissible) return
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [open, dismissible, onClose])

  // 열릴 때 초점을 창으로 옮기고, 닫힐 때 원래 요소로 돌려준다
  useEffect(() => {
    if (!open) return
    const previous = document.activeElement instanceof HTMLElement ? document.activeElement : null
    dialogRef.current?.focus()
    return () => {
      if (previous?.isConnected) previous.focus()
    }
  }, [open])

  if (!open) return null

  const onDialogKeyDown = (e: ReactKeyboardEvent<HTMLDivElement>) => {
    if (e.key !== 'Tab' || !dialogRef.current) return
    const items = focusableIn(dialogRef.current)
    if (items.length === 0) {
      e.preventDefault()
      return
    }
    const first = items[0]
    const last = items[items.length - 1]
    const active = document.activeElement
    if (e.shiftKey && (active === first || active === dialogRef.current)) {
      e.preventDefault()
      last.focus()
    } else if (!e.shiftKey && active === last) {
      e.preventDefault()
      first.focus()
    }
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-backdrop p-4"
      onClick={dismissible ? onClose : undefined}
      data-testid="modal-backdrop"
    >
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        tabIndex={-1}
        className="max-h-full w-full max-w-[520px] overflow-y-auto rounded-dialog bg-surface p-6 text-sm text-ink shadow-dialog break-words focus:outline-none"
        onClick={(e) => e.stopPropagation()}
        onKeyDown={onDialogKeyDown}
      >
        <div className="mb-4 flex items-start justify-between gap-2">
          <h2 id={titleId} className="pt-1 text-base leading-snug font-semibold text-ink">
            {title}
          </h2>
          <button
            type="button"
            aria-label={t('common.close')}
            disabled={!dismissible}
            onClick={onClose}
            className="-mt-1 -mr-2 inline-flex min-h-9 min-w-9 items-center justify-center rounded-md text-sub transition-colors duration-100 hover:bg-hover focus-visible:outline-2 focus-visible:outline-accent disabled:cursor-not-allowed disabled:opacity-40 lg:min-h-8 lg:min-w-8"
          >
            ✕
          </button>
        </div>
        {children}
      </div>
    </div>
  )
}
