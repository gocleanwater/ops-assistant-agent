import {
  HOLDS_SEGMENT,
  NOT_GROUPED_SEGMENT,
  PREP_CARDS_SEGMENT,
  REPLAY_SEGMENT,
  UNGROUPED_SEGMENT,
} from './paths'

export type MenuKey = 'issues' | 'holds' | 'prepCards' | 'replay'

/** 지금 경로(/apps/:packageId 아래 첫 조각)가 어느 메뉴에 속하는지 */
export function menuKeyOf(pathname: string): MenuKey {
  const segment = pathname.split('/')[3] ?? ''
  if (
    segment === HOLDS_SEGMENT ||
    segment === UNGROUPED_SEGMENT ||
    segment === NOT_GROUPED_SEGMENT
  ) {
    return 'holds'
  }
  if (segment === PREP_CARDS_SEGMENT || segment === 'updates' || segment === 'basis-issues') {
    return 'prepCards'
  }
  if (segment === REPLAY_SEGMENT) return 'replay'
  return 'issues'
}
