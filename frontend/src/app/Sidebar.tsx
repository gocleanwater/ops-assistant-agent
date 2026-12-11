import { Link, useLocation, useNavigate } from 'react-router-dom'
import { isMockMode } from '@/api'
import { useMeta, useTimeline } from '@/api/hooks'
import { Badge } from '@/components/Badge'
import { useReplay } from '@/features/replay/replayContext'
import { MOCK_MODE_NOTE } from '@/lib/labels'
import { menuKeyOf } from './menu'
import {
  appPath,
  holdsPath,
  prepCardsPath,
  replayPath,
} from './paths'
import { ResetControl } from './ResetControl'
import { useServerWakeNotice } from './useServerWakeNotice'

export const APP_TITLE = '업데이트 운영 에이전트'
export const WAKE_NOTICE = '서버를 깨우는 중입니다(최대 1분)'
export const MENU_LABEL = '메뉴'
export const MENU_ISSUES = '이슈'
export const MENU_HOLDS = '보류함'
export const MENU_PREP_CARDS = '준비 카드'
export const MENU_REPLAY = '새 글 넣기'
export const REPLAY_BUSY_NOTE = '처리 중'

function MenuRow({
  to,
  label,
  current,
  note,
}: {
  to: string
  label: string
  current: boolean
  /** 메뉴 이름 아래 작은 글자(서버가 준 건수, "처리 중") */
  note?: string | null
}) {
  return (
    <li className="shrink-0 lg:shrink">
      <Link
        to={to}
        aria-current={current ? 'page' : undefined}
        className={`flex min-h-9 flex-col justify-center rounded-md px-2.5 py-1.5 text-sm text-ink transition-colors duration-100 ${
          current ? 'bg-active font-medium' : 'hover:bg-hover'
        }`}
      >
        <span className="whitespace-nowrap">{label}</span>
        {note && <span className="text-xs font-normal whitespace-nowrap text-sub tabular-nums">{note}</span>}
      </Link>
    </li>
  )
}

/**
 * 왼쪽 메뉴 단 (DESIGN 5장). 넓은 화면(1024px 이상)에서는 폭 232px 세로 단,
 * 좁은 화면에서는 위쪽 가로 메뉴 줄(가로 스크롤)이 된다.
 * 메뉴에는 화면이 센 숫자를 넣지 않는다. 보류함 아래 건수는 서버가 준 값 그대로다.
 */
export function Sidebar({ packageId }: { packageId: string }) {
  const navigate = useNavigate()
  const location = useLocation()
  const meta = useMeta()
  const timeline = useTimeline(packageId)
  const replay = useReplay()
  const slow = useServerWakeNotice()
  const current = menuKeyOf(location.pathname)
  const holdCounts = timeline.data?.holdCounts

  return (
    <aside
      aria-label="메뉴 단"
      className="flex shrink-0 flex-col gap-3 border-b border-line bg-side px-3 py-3 lg:h-screen lg:w-[232px] lg:gap-6 lg:overflow-y-auto lg:border-r lg:border-b-0 lg:py-4"
    >
      <div className="flex flex-wrap items-center gap-x-3 gap-y-2 px-1 lg:flex-col lg:items-stretch lg:px-1.5">
        <p className="text-sm leading-[1.5] font-semibold text-ink">{APP_TITLE}</p>
        {meta.data && (
          <label className="flex min-w-0 items-center text-sm text-ink">
            <span className="sr-only">앱 선택</span>
            <select
              aria-label="앱 선택"
              value={packageId}
              onChange={(e) => navigate(appPath(e.target.value))}
              className="min-h-9 w-full max-w-full rounded-md border border-line-strong bg-surface px-2 text-sm text-ink transition-colors duration-100 hover:bg-hover lg:min-h-8"
            >
              {meta.data.apps.map((app) => (
                <option key={app.packageId} value={app.packageId}>
                  {app.nameKo}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>

      <nav aria-label={MENU_LABEL} className="-mx-1 overflow-x-auto px-1 lg:mx-0 lg:overflow-visible lg:px-0">
        <ul className="flex gap-1 lg:flex-col lg:gap-0.5">
          <MenuRow to={appPath(packageId)} label={MENU_ISSUES} current={current === 'issues'} />
          <MenuRow
            to={holdsPath(packageId)}
            label={MENU_HOLDS}
            current={current === 'holds'}
            note={holdCounts ? `리뷰 ${holdCounts.review} · 문의 ${holdCounts.inquiry}` : null}
          />
          <MenuRow to={prepCardsPath(packageId)} label={MENU_PREP_CARDS} current={current === 'prepCards'} />
          <MenuRow
            to={replayPath(packageId)}
            label={MENU_REPLAY}
            current={current === 'replay'}
            note={replay.busy && current !== 'replay' ? REPLAY_BUSY_NOTE : null}
          />
        </ul>
      </nav>

      <div className="flex flex-wrap items-center gap-x-3 gap-y-2 px-1 lg:mt-auto lg:flex-col lg:items-start lg:px-1.5">
        {meta.data && <span className="text-xs text-sub tabular-nums">데모 기준일 {meta.data.demoDate}</span>}
        <ResetControl packageId={packageId} onReset={replay.dismiss} />
        {isMockMode && <Badge tone="orange">{MOCK_MODE_NOTE}</Badge>}
        {/* 화면 낭독기가 읽도록 영역은 늘 두고 글자만 넣고 뺀다 */}
        <span
          role="status"
          aria-live="polite"
          data-testid="wake-notice"
          className="text-xs font-medium text-ink"
        >
          {slow && WAKE_NOTICE}
        </span>
      </div>
    </aside>
  )
}
