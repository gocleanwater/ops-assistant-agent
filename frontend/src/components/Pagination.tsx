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
  return (
    <div className="flex flex-wrap items-center justify-between gap-2 text-sm text-sub">
      <span className="tabular-nums">
        {t('pagination.range', { from, to, total })}
      </span>
      <span className="flex gap-2">
        <Button disabled={page <= 0} onClick={() => onPageChange(page - 1)}>
          {t('pagination.prev')}
        </Button>
        <Button disabled={to >= total} onClick={() => onPageChange(page + 1)}>
          {t('pagination.next')}
        </Button>
      </span>
    </div>
  )
}
