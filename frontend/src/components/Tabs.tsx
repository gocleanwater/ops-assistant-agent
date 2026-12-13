import { useEffect, useRef, type KeyboardEvent, type ReactNode } from 'react'
import { Link, useNavigate, type To } from 'react-router-dom'
import { KEEP_FOCUS_STATE, tabId, tabPanelId, type KeepFocusState } from './tabIds'

export interface TabItem {
  id: string
  label: ReactNode
  /** 누르면 갈 곳. 경로식이면 경로, ?tab= 식이면 useSearchTab의 toFor(id) */
  to: To
}

/**
 * 밑줄식 탭 (DESIGN 6장). 탭 하나가 링크라 주소(경로나 ?tab=)가 고른 탭을 정한다.
 * role=tablist/tab, aria-selected, 좌우 화살표·Home·End로 옮겨 가며 바로 연다.
 * withPanels가 true면 각 탭에 aria-controls로 TabPanel을 잇는다(?tab= 식). 경로식 탭은 false로 둔다.
 */
export function Tabs({
  label,
  idBase,
  items,
  value,
  withPanels = false,
}: {
  /** 탭 줄 이름(aria-label) */
  label: string
  idBase: string
  items: TabItem[]
  /** 고른 탭 id */
  value: string
  withPanels?: boolean
}) {
  const navigate = useNavigate()
  const refs = useRef<(HTMLAnchorElement | null)[]>([])
  const selectedIndex = items.findIndex((item) => item.id === value)

  // 좁은 화면에서 탭 줄이 넘칠 때 고른 탭이 줄 밖에 남지 않게 한다. 세로로는 움직이지 않는다.
  useEffect(() => {
    refs.current[selectedIndex]?.scrollIntoView?.({ block: 'nearest', inline: 'nearest' })
  }, [selectedIndex])

  const onKeyDown = (e: KeyboardEvent<HTMLAnchorElement>, index: number) => {
    let next = -1
    if (e.key === 'ArrowRight') next = (index + 1) % items.length
    else if (e.key === 'ArrowLeft') next = (index - 1 + items.length) % items.length
    else if (e.key === 'Home') next = 0
    else if (e.key === 'End') next = items.length - 1
    if (next < 0) return
    e.preventDefault()
    // 경로식 탭은 화면 요소가 새로 그려져 지금 링크가 사라진다. 새 탭에 초점을 두라고 AppShell에 알린다.
    const state: KeepFocusState = { [KEEP_FOCUS_STATE]: tabId(idBase, items[next].id) }
    navigate(items[next].to, { replace: true, state })
    refs.current[next]?.focus()
  }

  return (
    <div role="tablist" aria-label={label} className="flex gap-5 overflow-x-auto overflow-y-hidden border-b border-line">
      {items.map((item, index) => {
        const selected = item.id === value
        return (
          <Link
            key={item.id}
            ref={(el) => {
              refs.current[index] = el
            }}
            id={tabId(idBase, item.id)}
            role="tab"
            to={item.to}
            replace
            aria-selected={selected}
            aria-controls={withPanels ? tabPanelId(idBase, item.id) : undefined}
            tabIndex={selected ? 0 : -1}
            onKeyDown={(e) => onKeyDown(e, index)}
            className={`-mb-px inline-flex min-h-10 shrink-0 items-center border-b-2 text-sm whitespace-nowrap transition-colors duration-100 focus-visible:-outline-offset-2 ${
              selected
                ? 'border-ink font-medium text-ink'
                : 'border-transparent text-sub hover:text-ink'
            }`}
          >
            {item.label}
          </Link>
        )
      })}
    </div>
  )
}

/**
 * 탭 패널. 고르지 않은 패널도 그려 두고 hidden으로 숨긴다.
 * 그래서 초안을 고치던 입력 같은 상태가 탭을 넘겨도 사라지지 않는다.
 */
export function TabPanel({
  idBase,
  id,
  selected,
  children,
  className = '',
}: {
  idBase: string
  id: string
  selected: boolean
  children: ReactNode
  className?: string
}) {
  return (
    <div
      role="tabpanel"
      id={tabPanelId(idBase, id)}
      aria-labelledby={tabId(idBase, id)}
      hidden={!selected}
      tabIndex={0}
      className={`pt-6 focus-visible:outline-offset-4 ${className}`}
    >
      {children}
    </div>
  )
}
