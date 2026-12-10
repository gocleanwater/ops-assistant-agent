import { Link } from 'react-router-dom'
import type { TimelineUpdate } from '@/api/types'
import { prepCardPath } from '@/app/paths'
import { SyntheticBadge } from '@/components/Badge'
import { Button } from '@/components/Button'
import { ESTIMATED_DATE_NOTE, prepCardStatusLabel, updateStatusLabel } from '@/lib/labels'
import { IssueCard } from './IssueCard'

export const DATE_UNKNOWN_NOTE = '출시일 알 수 없음'
export const NO_ISSUES_NOTE = '이슈 없음'
export const REGISTER_LABEL = '릴리스 노트 등록'
export const PREP_CARD_LABEL = '준비 카드'
export const NOT_CONNECTED_TITLE = '다음 단계에서 연결'

/** 업데이트 한 칸: 한 줄 요약 + 그 아래 이슈 카드 */
export function UpdateRow({
  packageId,
  update,
  selectedIssueId,
  onRegisterReleaseNote,
  locked = false,
}: {
  packageId: string
  update: TimelineUpdate
  selectedIssueId?: string
  onRegisterReleaseNote?: (updateId: string) => void
  /** 재생 중이면 잠근다 */
  locked?: boolean
}) {
  const planned = update.status === 'PLANNED'
  return (
    <article aria-label={`업데이트 ${update.label}`} className="min-w-0 space-y-2 rounded-lg border border-gray-200 bg-white p-2">
      <div className="space-y-1">
        <div className="flex flex-wrap items-center gap-1">
          <span className="text-sm font-semibold break-words text-gray-900">{update.label}</span>
          {update.synthetic && <SyntheticBadge />}
        </div>
        <p className="text-xs text-gray-600">
          {update.baseDate ?? DATE_UNKNOWN_NOTE}
          {update.baseDateEstimated && <span> · {ESTIMATED_DATE_NOTE}</span>}
          {/* 기준일 칸이 이미 "출시일 알 수 없음"이라 같은 상태 이름은 되풀이하지 않는다 */}
          {update.status !== 'DATE_UNKNOWN' && <span> · {updateStatusLabel(update.status)}</span>}
        </p>
        {planned &&
          (update.releaseNoteRegistered ? (
            <p className="flex flex-wrap items-center gap-2 text-sm">
              <Link
                to={prepCardPath(packageId, update.id)}
                className="font-medium text-indigo-700 underline"
              >
                {PREP_CARD_LABEL}
              </Link>
              {update.prepCardStatus && (
                <span className="text-xs text-gray-600">{prepCardStatusLabel(update.prepCardStatus)}</span>
              )}
            </p>
          ) : (
            <Button
              variant="primary"
              disabled={!onRegisterReleaseNote || locked}
              title={onRegisterReleaseNote ? undefined : NOT_CONNECTED_TITLE}
              onClick={() => onRegisterReleaseNote?.(update.id)}
            >
              {REGISTER_LABEL}
            </Button>
          ))}
      </div>
      {update.issues.length === 0 ? (
        <p className="text-sm text-gray-500">{NO_ISSUES_NOTE}</p>
      ) : (
        <ul className="space-y-2">
          {update.issues.map((issue) => (
            <IssueCard
              key={issue.id}
              packageId={packageId}
              issue={issue}
              selected={issue.id === selectedIssueId}
            />
          ))}
        </ul>
      )}
    </article>
  )
}
