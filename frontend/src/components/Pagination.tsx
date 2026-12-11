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
  const from = total === 0 ? 0 : page * size + 1
  const to = Math.min((page + 1) * size, total)
  return (
    <div className="flex flex-wrap items-center justify-between gap-2 text-sm text-sub">
      <span className="tabular-nums">
        {from}–{to} / 전체 {total}건
      </span>
      <span className="flex gap-2">
        <Button disabled={page <= 0} onClick={() => onPageChange(page - 1)}>
          이전
        </Button>
        <Button disabled={to >= total} onClick={() => onPageChange(page + 1)}>
          다음
        </Button>
      </span>
    </div>
  )
}
