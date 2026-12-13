// 이슈 상세 화면에서만 쓰는 문구 만들기와 상수. 문구 자체는 사전(@/i18n)에 있다.

import type { IssueDetail } from '@/api/types'
import type { MessageKey, Translate } from '@/i18n'
import { formatShortDate } from '@/lib/format'

export const MISSING_PARAM = 'missing'
/** 묶인 글 한 쪽의 건수 (02-functional-spec 5.3 7번, 04-api 0.1 최대 20) */
export const POST_PAGE_SIZE = 20

export function boundPostsTitle(t: Translate, total: number): string {
  return t('issue.boundPostsTitle', { total })
}

export function filterNotice(t: Translate, label: string): string {
  return t('issue.filterNotice', { label })
}

export function relatedItemText(t: Translate, title: string): string {
  return t('issue.relatedItem', { title })
}

export function overlapsText(t: Translate, items: { label: string; shortDate: string }[]): string {
  return t('issue.overlaps', { items: items.map((i) => `${i.label}(${i.shortDate})`).join(', ') })
}

export function channelCountsText(t: Translate, review: number, inquiry: number): string {
  return t('issue.channelCounts', { review, inquiry })
}

export function clauseButtonLabel(t: Translate, number: string): string {
  return t('issue.clauseButton', { number })
}

export function missingButtonLabel(t: Translate, label: string, missing: number): string {
  return t('issue.missingButton', { label, missing })
}

/* 이슈 상세 화면의 탭과 머리 (DESIGN 7.2). 탭·뒤로 링크 이름만 새로 생긴 글자다 */
export const ISSUE_TAB_IDS = ['overview', 'posts', 'actions', 'drafts'] as const
export type IssueTabId = (typeof ISSUE_TAB_IDS)[number]
export const DEFAULT_ISSUE_TAB: IssueTabId = 'overview'
export const ISSUE_TAB_LABEL_KEYS: Record<IssueTabId, MessageKey> = {
  overview: 'issue.tab.overview',
  posts: 'issue.tab.posts',
  actions: 'issue.tab.actions',
  drafts: 'issue.tab.drafts',
}
export const ISSUE_TABS_ID = 'issue'

/** 묶인 글 total을 아직 받지 못했을 때 */
export const STAT_PENDING = '–'

/** 기준 업데이트 한 줄 (예전 머리의 문구 그대로) */
export function baseUpdateText(t: Translate, issue: IssueDetail): string {
  const base = issue.impact.baseUpdate
  if (!base) return t('common.noBaseUpdate')
  const params = { label: base.label, date: formatShortDate(base.baseDate) }
  return base.baseDateEstimated
    ? t('issue.baseUpdateEstimated', { ...params, note: t('common.estimatedDateNote') })
    : t('issue.baseUpdate', params)
}
