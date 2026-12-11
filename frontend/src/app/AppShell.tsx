import { useEffect, useRef, type RefObject } from 'react'
import { Outlet, useLocation, useParams } from 'react-router-dom'
import { useMeta } from '@/api/hooks'
import { ErrorNotice } from '@/components/Feedback'
import { PAGE_TITLE_ATTR } from '@/components/Page'
import { KEEP_FOCUS_STATE, type KeepFocusState } from '@/components/tabIds'
import { ITEM_PARAM } from '@/features/prepcard/text'
import { ReplayProvider } from '@/features/replay/ReplayProvider'
import { Sidebar } from './Sidebar'
import { SiteBanner } from './SiteBanner'

/** meta를 못 불러오면 안내 문구 띠 아래에 오류를 보인다 */
function MetaError() {
  const meta = useMeta()
  if (!meta.isError) return null
  return (
    <div className="border-b border-line px-4 py-3 lg:px-10">
      <ErrorNotice error={meta.error} onRetry={() => void meta.refetch()} />
    </div>
  )
}

/** 화면 전체를 바꾸는 쿼리 이름. 준비 카드의 ?item=은 목록과 항목 화면을 오가므로 경로가 바뀐 것과 같이 본다 */
const SCREEN_QUERY_KEYS = [ITEM_PARAM]

function screenKey(pathname: string, search: string): string {
  const params = new URLSearchParams(search)
  const parts = SCREEN_QUERY_KEYS.map((key) => `${key}=${params.get(key) ?? ''}`)
  return `${pathname}?${parts.join('&')}`
}

/**
 * 화면이 바뀌면(경로, 또는 ?item= 같은 화면을 바꾸는 쿼리) 본문 스크롤을 맨 위로 올리고 화면 제목(h1)에 초점을 옮긴다.
 * 제목이 아직 없으면(불러오는 중) 본문(main)에 초점을 두고, 제목이 생기면 그때 제목으로 옮긴다. 처음 그릴 때와 ?tab= 같은 쿼리만 바뀔 때는 하지 않는다.
 * 경로식 탭을 화살표 키로 옮긴 경우(location.state에 초점 둘 요소 id가 있음)에는 제목 대신 그 탭에 초점을 둔다.
 */
function useResetOnNavigate(mainRef: RefObject<HTMLElement | null>) {
  const location = useLocation()
  const key = screenKey(location.pathname, location.search)
  const previousKey = useRef(key)
  const keepFocusId = (location.state as KeepFocusState | null)?.[KEEP_FOCUS_STATE]
  useEffect(() => {
    if (previousKey.current === key) return
    previousKey.current = key
    const main = mainRef.current
    if (!main) return
    main.scrollTop = 0
    if (document.documentElement) document.documentElement.scrollTop = 0
    const kept = keepFocusId ? document.getElementById(keepFocusId) : null
    if (kept) {
      kept.focus({ preventScroll: true })
      return
    }
    const findTitle = () => main.querySelector<HTMLElement>(`[${PAGE_TITLE_ATTR}]`)
    const title = findTitle()
    if (title) {
      title.focus({ preventScroll: true })
      return
    }
    main.focus({ preventScroll: true })
    // 제목이 불러온 뒤에 생기면, 그동안 운영자가 초점을 옮기지 않았을 때만 제목으로 옮긴다
    const observer = new MutationObserver(() => {
      const late = findTitle()
      if (!late) return
      observer.disconnect()
      if (document.activeElement === main) late.focus({ preventScroll: true })
    })
    observer.observe(main, { childList: true, subtree: true })
    return () => observer.disconnect()
  }, [key, keepFocusId, mainRef])
}

/**
 * 화면 틀 (DESIGN 5장): 왼쪽 메뉴 단 + 오른쪽 본문. 본문 맨 위에 안내 문구 띠, 그 아래 화면 하나(Outlet).
 * 넓은 화면(1024px 이상)에서는 화면 높이의 한 판이고 메뉴 단과 본문이 따로 스크롤한다.
 * 좁은 화면에서는 메뉴 단이 위쪽 가로 메뉴 줄이 되고 문서 전체가 스크롤한다.
 * 재생 상태(ReplayProvider)는 틀에 두어 화면을 옮겨도 이어진다.
 */
export function AppShell() {
  const { packageId = '' } = useParams()
  const mainRef = useRef<HTMLElement>(null)
  useResetOnNavigate(mainRef)

  return (
    <div className="min-h-screen bg-bg text-ink lg:flex lg:h-screen lg:overflow-hidden">
      <ReplayProvider packageId={packageId}>
        <Sidebar packageId={packageId} />
        <main
          ref={mainRef}
          tabIndex={-1}
          className="min-w-0 flex-1 focus:outline-none lg:h-screen lg:overflow-y-auto"
        >
          <SiteBanner />
          <MetaError />
          <Outlet />
        </main>
      </ReplayProvider>
    </div>
  )
}
