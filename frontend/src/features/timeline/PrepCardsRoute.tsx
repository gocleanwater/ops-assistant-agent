import type { ReactNode } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import type { TimelineUpdate } from '@/api/types'
import { prepCardPath, replayPath } from '@/app/paths'
import { SyntheticBadge } from '@/components/Badge'
import { Button } from '@/components/Button'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { EmptyNote, Page } from '@/components/Page'
import { useReplay } from '@/features/replay/replayContext'
import { prepCardStatusLabel } from '@/lib/labels'
import { UpdateDateLine } from './UpdateRow'
import { useTimeline } from './useTimeline'
import { useT } from '@/i18n'

/** 행마다 같은 글자인 버튼·링크의 이름에 대상을 붙인다. 보이는 글자로 시작해 음성 입력과도 맞는다 */
const targetLabel = (visible: string, updateLabel: string) => `${visible} (${updateLabel})`

/** 예정 업데이트 한 행: 등록했으면 준비 카드 링크와 카드 상태, 아니면 "릴리스 노트 등록" */
function PlannedUpdateRow({
  packageId,
  update,
  locked,
  onRegister,
}: {
  packageId: string
  update: TimelineUpdate
  /** 재생 중이면 잠근다 */
  locked: boolean
  onRegister: (updateId: string) => void
}) {
  const t = useT()
  return (
    <li>
      <article
        aria-label={t('common.updateAria', { label: update.label })}
        className="flex min-h-10 flex-wrap items-center justify-between gap-x-4 gap-y-2 px-3 py-2"
      >
        <div className="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1">
          <span className="text-sm font-semibold break-words text-ink">{update.label}</span>
          {update.synthetic && <SyntheticBadge />}
          <UpdateDateLine update={update} />
        </div>
        {update.releaseNoteRegistered ? (
          <p className="flex flex-wrap items-center gap-2 text-sm">
            {update.prepCardStatus && (
              <span className="text-xs text-sub">{prepCardStatusLabel(t, update.prepCardStatus)}</span>
            )}
            <Link
              to={prepCardPath(packageId, update.id)}
              aria-label={targetLabel(t('prepCardsRoute.prepCardLabel'), update.label)}
              className="font-medium text-accent underline underline-offset-2"
            >
              {t('prepCardsRoute.prepCardLabel')}
            </Link>
          </p>
        ) : (
          <Button
            variant="primary"
            size="sm"
            disabled={locked}
            aria-label={targetLabel(t('prepCardsRoute.registerLabel'), update.label)}
            onClick={() => onRegister(update.id)}
          >
            {t('prepCardsRoute.registerLabel')}
          </Button>
        )}
      </article>
    </li>
  )
}

/**
 * 준비 카드 목록 화면. 타임라인의 예정(PLANNED) 업데이트를 서버 순서 그대로 한 행씩 둔다.
 * "릴리스 노트 등록"을 누르면 처리 과정이 보이도록 새 글 넣기 화면으로 옮기고,
 * 재생이 끝나면 ReplayProvider가 그 준비 카드로 보낸다.
 */
export function PrepCardsRoute() {
  const t = useT()
  const { packageId = '' } = useParams()
  const navigate = useNavigate()
  const timeline = useTimeline(packageId)
  const replay = useReplay()

  const register = (updateId: string) => {
    replay.registerReleaseNote(updateId)
    navigate(replayPath(packageId))
  }

  let body: ReactNode
  if (timeline.isPending) {
    body = <LoadingBlock />
  } else if (!timeline.data) {
    body = <ErrorNotice error={timeline.error} onRetry={() => void timeline.refetch()} />
  } else {
    const planned = timeline.data.updates.filter((u) => u.status === 'PLANNED')
    body = (
      <div className="space-y-4">
        {timeline.isError && (
          <ErrorNotice error={timeline.error} onRetry={() => void timeline.refetch()} />
        )}
        {planned.length === 0 ? (
          <EmptyNote>{t('prepCardsRoute.noPlannedUpdates')}</EmptyNote>
        ) : (
          <ul aria-label={t('prepCardsRoute.plannedLabel')} className="divide-y divide-line">
            {planned.map((update) => (
              <PlannedUpdateRow
                key={update.id}
                packageId={packageId}
                update={update}
                locked={replay.busy}
                onRegister={register}
              />
            ))}
          </ul>
        )}
      </div>
    )
  }

  return <Page title={t('prepCardsRoute.prepCardsTitle')}>{body}</Page>
}
