import { useEffect, useRef } from 'react'
import { useT } from '@/i18n'
import { Button } from './Button'

/** page는 0부터. 표시 범위 숫자만 만들고 다른 집계는 하지 않는다. */
export function Pagination({
  page,
  size,
  total,
  onPageChange,
}: {
  page: number
  size: number
  total: number
  onPageChange: (page: number) => void
}) {
  const t = useT()
  const from = total === 0 ? 0 : page * size + 1
  const to = Math.min((page + 1) * size, total)
  const atFirst = page <= 0
  const atLast = to >= total
  const prevRef = useRef<HTMLButtonElement>(null)
  const nextRef = useRef<HTMLButtonElement>(null)
  const lastPressed = useRef<'prev' | 'next' | null>(null)

  // 누른 버튼이 끝 쪽에 닿아 꺼지면 초점이 사라진다. 그때는 반대쪽 버튼으로 초점을 옮긴다.
  useEffect(() => {
    if (lastPressed.current === 'next' && atLast && !atFirst) prevRef.current?.focus()
    else if (lastPressed.current === 'prev' && atFirst && !atLast) nextRef.current?.focus()
    else return
    lastPressed.current = null
  }, [atFirst, atLast])
  return (
    <div className="flex flex-wrap items-center justify-between gap-2 text-sm text-sub">
      <span className="tabular-nums">
        {t('pagination.range', { from, to, total })}
      </span>
      <span className="flex gap-2">
        <Button
          ref={prevRef}
          disabled={atFirst}
          onClick={() => {
            lastPressed.current = 'prev'
            onPageChange(page - 1)
          }}
        >
          {t('pagination.prev')}
        </Button>
        <Button
          ref={nextRef}
          disabled={atLast}
          onClick={() => {
            lastPressed.current = 'next'
            onPageChange(page + 1)
          }}
        >
          {t('pagination.next')}
        </Button>
      </span>
    </div>
  )
}
