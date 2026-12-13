import { useLayoutEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { useT } from '@/i18n'

/**
 * 접는 부품 (DESIGN 8.1). 네이티브 `<details>`/`<summary>`라 접힌 내용도 문서 안에 그대로 있다.
 * 열고 닫는 상태는 서버나 주소에 저장하지 않는다.
 */
export function Disclosure({
  summary,
  children,
  defaultOpen = false,
  className = '',
  summaryAriaLabel,
}: {
  summary: string
  children: ReactNode
  defaultOpen?: boolean
  className?: string
  /** 같은 글자의 접기가 여러 개일 때 구분하는 이름(예: 글 ID를 붙인 이름). 보이는 글자로 시작하게 쓴다 */
  summaryAriaLabel?: string
}) {
  return (
    <details open={defaultOpen || undefined} className={`group ${className}`}>
      <summary aria-label={summaryAriaLabel} className="inline-flex min-h-9 cursor-pointer list-none items-center gap-1 rounded-md text-xs text-sub select-none hover:text-ink lg:min-h-7 [&::-webkit-details-marker]:hidden">
        <span aria-hidden="true" className="group-open:hidden">
          ▸
        </span>
        <span aria-hidden="true" className="hidden group-open:inline">
          ▾
        </span>
        {summary}
      </summary>
      <div className="mt-2">{children}</div>
    </details>
  )
}

const CLAMP_CLASS = { 2: 'line-clamp-2', 3: 'line-clamp-3' } as const

/**
 * 글을 정해진 줄 수까지만 보이게 하고 글자 버튼으로 전부 보이게 한다 (DESIGN 8.2).
 * 글은 항상 DOM에 전부 있다. 넘치지 않거나 잴 수 없는 환경(jsdom)에서는 버튼을 그리지 않는다.
 * 글 요소와 버튼을 한 부모 안에 나란히 둔다(래퍼를 만들지 않는다). `className`은 글 요소에 붙는다.
 */
export function ClampedText({
  text,
  lines = 3,
  moreLabel,
  lessLabel,
  className = '',
  prefix,
  after,
  lang,
  buttonAriaLabel,
}: {
  text: string
  lines?: 2 | 3
  moreLabel: string
  lessLabel?: string
  className?: string
  /** 글 앞에 붙는 작은 표시(예: 이유 머리말). 글과 같은 줄 수 안에 들어간다 */
  prefix?: ReactNode
  /** 글 뒤에 같은 상자 안에 붙는 내용(예: 발췌 아래 기계 번역). 글과 같은 줄 수 안에 들어간다 */
  after?: ReactNode
  /** 글의 언어(예: 일본어 원문이면 'ja'). 한자가 그 언어의 글꼴로 그려지게 한다 */
  lang?: string
  /** 같은 글자의 버튼이 여러 개일 때 구분하는 이름을 만든다(보이는 글자를 받아 글 ID 등을 붙인다) */
  buttonAriaLabel?: (visibleLabel: string) => string
}) {
  const t = useT()
  const ref = useRef<HTMLParagraphElement>(null)
  const [expanded, setExpanded] = useState(false)
  const [overflowing, setOverflowing] = useState(false)

  useLayoutEffect(() => {
    const el = ref.current
    if (!el || expanded) return
    const measure = () => setOverflowing(el.scrollHeight > el.clientHeight)
    measure()
    // 닫힌 Disclosure 안에서는 처음에 잴 수 없다(크기 0). 열리거나 창 크기가 바뀌어
    // 글 상자 크기가 달라지면 다시 잰다. ResizeObserver가 없는 환경(jsdom)에서는 처음 한 번만 잰다.
    if (typeof ResizeObserver === 'undefined') return
    const observer = new ResizeObserver(measure)
    observer.observe(el)
    return () => observer.disconnect()
  }, [text, lines, expanded])

  return (
    <>
      <p ref={ref} lang={lang} className={`${className} ${expanded ? '' : CLAMP_CLASS[lines]}`}>
        {prefix}
        {text}
        {after}
      </p>
      {(overflowing || expanded) && (
        <button
          type="button"
          aria-expanded={expanded}
          aria-label={buttonAriaLabel?.(expanded ? (lessLabel ?? t('common.collapse')) : moreLabel)}
          onClick={() => setExpanded((v) => !v)}
          className="inline-flex min-h-9 items-center rounded-md text-xs text-sub hover:text-ink lg:min-h-7"
        >
          {expanded ? (lessLabel ?? t('common.collapse')) : moreLabel}
        </button>
      )}
    </>
  )
}
