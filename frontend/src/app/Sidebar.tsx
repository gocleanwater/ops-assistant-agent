import { Link, useLocation, useNavigate } from 'react-router-dom'
import { isMockMode } from '@/api'
import { useMeta, useTimeline } from '@/api/hooks'
import { Badge } from '@/components/Badge'
import { useReplay } from '@/features/replay/replayContext'
import { menuKeyOf } from './menu'
import {
  appPath,
  holdsPath,
  prepCardsPath,
  replayPath,
} from './paths'
import { LanguageSelect } from './LanguageSelect'
import { ResetControl } from './ResetControl'
import { useServerWakeNotice } from './useServerWakeNotice'
import { useLanguage, useT } from '@/i18n'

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
        className={`flex min-h-9 flex-col justify-center rounded-md px-2.5 py-1.5 text-sm text-ink transition-colors duration-100 focus-visible:-outline-offset-2 ${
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
  const t = useT()
  const { language } = useLanguage()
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
      aria-label={t('nav.sidebarLabel')}
      className="flex shrink-0 flex-col gap-3 border-b border-line bg-side px-3 py-3 lg:h-screen lg:w-[232px] lg:gap-6 lg:overflow-y-auto lg:border-r lg:border-b-0 lg:py-4"
    >
      <div className="flex flex-wrap items-center gap-x-3 gap-y-2 px-1 lg:flex-col lg:items-stretch lg:px-1.5">
        <p className="text-sm leading-[1.5] font-semibold text-ink">{t('nav.appTitle')}</p>
        {meta.data && (
          <label className="flex min-w-0 items-center text-sm text-ink">
            <span className="sr-only">{t('nav.appSelect')}</span>
            <select
              aria-label={t('nav.appSelect')}
              value={packageId}
              onChange={(e) => navigate(appPath(e.target.value))}
              className="min-h-9 w-full max-w-full rounded-md border border-line-strong bg-surface px-2 text-sm text-ink transition-colors duration-100 hover:bg-hover lg:min-h-8"
            >
              {meta.data.apps.map((app) => (
                <option key={app.packageId} value={app.packageId}>
                  {language === 'ja' ? app.nameJa : app.nameKo}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>

      <nav aria-label={t('nav.menuLabel')} className="-mx-1 overflow-x-auto px-1 lg:mx-0 lg:overflow-visible lg:px-0">
        <ul className="flex gap-1 lg:flex-col lg:gap-0.5">
          <MenuRow to={appPath(packageId)} label={t('nav.menuIssues')} current={current === 'issues'} />
          <MenuRow
            to={holdsPath(packageId)}
            label={t('nav.menuHolds')}
            current={current === 'holds'}
            note={holdCounts ? t('common.channelCounts', { review: holdCounts.review, inquiry: holdCounts.inquiry }) : null}
          />
          <MenuRow to={prepCardsPath(packageId)} label={t('nav.menuPrepCards')} current={current === 'prepCards'} />
          <MenuRow
            to={replayPath(packageId)}
            label={t('nav.menuReplay')}
            current={current === 'replay'}
            note={replay.busy && current !== 'replay' ? t('nav.replayBusyNote') : null}
          />
        </ul>
      </nav>

      <div className="flex flex-wrap items-center gap-x-3 gap-y-2 px-1 lg:mt-auto lg:flex-col lg:items-start lg:px-1.5">
        {meta.data && <span className="text-xs text-sub tabular-nums">{t('nav.demoDate', { date: meta.data.demoDate })}</span>}
        <ResetControl packageId={packageId} onResetStart={replay.dismiss} onReset={replay.dismiss} />
        <LanguageSelect />
        {isMockMode && <Badge tone="orange">{t('common.mockModeNote')}</Badge>}
        {/* 화면 낭독기가 읽도록 영역은 늘 두고 글자만 넣고 뺀다 */}
        <span
          role="status"
          aria-live="polite"
          data-testid="wake-notice"
          className="text-xs font-medium text-ink"
        >
          {slow && t('nav.wakeNotice')}
        </span>
      </div>
    </aside>
  )
}
