import { useEffect, useRef } from 'react'
import { Outlet, useLocation, useMatch, useParams } from 'react-router-dom'
import { ProcessPanel } from '@/features/replay/ProcessPanel'
import { ReplayProvider } from '@/features/replay/ReplayProvider'
import { useReplay } from '@/features/replay/replayContext'
import { TimelinePanel } from '@/features/timeline/TimelinePanel'
import { ISSUE_PATTERN } from './paths'
import { TopBar } from './TopBar'

/** 세 단이 되는 최소 폭(Tailwind xl). 이보다 좁으면 위아래로 쌓는다 */
const WIDE_QUERY = '(min-width: 1280px)'

/** 왼쪽 단: 타임라인에 재생 동작과 처리 과정 영역을 잇는다 */
function TimelineAside({ packageId, selectedIssueId }: { packageId: string; selectedIssueId?: string }) {
  const replay = useReplay()
  return (
    <TimelinePanel
      packageId={packageId}
      selectedIssueId={selectedIssueId}
      onPlayPendingPost={replay.playPost}
      onRegisterReleaseNote={replay.registerReleaseNote}
      replayBusy={replay.busy}
      processSlot={<ProcessPanel packageId={packageId} />}
    />
  )
}

/** 위쪽 띠: 되돌리기에 성공하면 재생 상태와 관계없이 처리 과정 영역을 비운다 (02-functional-spec 4.6) */
function ReplayAwareTopBar({ packageId }: { packageId: string }) {
  const replay = useReplay()
  return <TopBar packageId={packageId} onReset={replay.dismiss} />
}

/**
 * 위쪽 띠 + 본문. 왼쪽은 항상 타임라인이고 가운데·오른쪽은 라우트 element(Outlet)가
 * CenterPane / RightPane으로 내놓는다.
 */
export function AppShell() {
  const { packageId = '' } = useParams()
  const issueMatch = useMatch(ISSUE_PATTERN)
  const location = useLocation()
  const bodyRef = useRef<HTMLDivElement>(null)
  const previousPath = useRef(location.pathname)

  // 좁은 화면에서 경로가 바뀌면 가운데 단으로 스크롤한다. 넓은 화면에서는 하지 않는다.
  useEffect(() => {
    if (previousPath.current === location.pathname) return
    previousPath.current = location.pathname
    const wide = typeof window.matchMedia === 'function' && window.matchMedia(WIDE_QUERY).matches
    if (wide) return
    bodyRef.current
      ?.querySelector('[data-pane="center"]')
      ?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
  }, [location.pathname])

  return (
    // 넓은 화면: 화면 높이의 한 판, 위쪽 띠는 고정이고 세 단이 따로 스크롤한다 (DESIGN 5장).
    // 좁은 화면: 위에서 아래로 쌓고 문서 전체가 스크롤한다. 단 사이는 선으로 나눈다.
    <div className="min-h-screen bg-bg text-ink xl:flex xl:h-screen xl:flex-col xl:overflow-hidden">
      <ReplayProvider packageId={packageId}>
        <ReplayAwareTopBar packageId={packageId} />
        <div
          ref={bodyRef}
          className="grid grid-cols-1 divide-y divide-line xl:min-h-0 xl:flex-1 xl:grid-cols-[320px_minmax(0,1fr)_420px] xl:grid-rows-[minmax(0,1fr)] xl:divide-y-0"
        >
          <aside
            aria-label="업데이트 타임라인"
            className="min-w-0 bg-side px-3 py-4 xl:overflow-y-auto xl:border-r xl:border-line"
          >
            <TimelineAside packageId={packageId} selectedIssueId={issueMatch?.params.issueId} />
          </aside>
          <Outlet />
        </div>
      </ReplayProvider>
    </div>
  )
}
