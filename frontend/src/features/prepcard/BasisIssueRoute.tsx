// 근거 이슈 라우트 (SC-5 ④): 준비 카드가 근거로 인용한 이슈를 근거 기준 시각(고정 데이터)으로 본다.
// 돌아갈 준비 카드는 ?from=<updateId>로 넘겨받는다. 없으면 돌아가기 링크를 그리지 않는다.

import { Link, useParams, useSearchParams } from 'react-router-dom'
import { CenterPane, RightPane } from '@/app/panes'
import { issuePath, prepCardPath } from '@/app/paths'
import { IssueDetail } from '@/features/issue/IssueDetail'
import {
  BACK_TO_PREP_CARD,
  BASIS_DRAFTS_PANE,
  BASIS_FIXED_NOTICE,
  BASIS_ISSUE_PANE,
  BASIS_NO_DECISION,
  FROM_PARAM,
  VIEW_CURRENT_ISSUE,
} from './text'

const LINK_CLASSES =
  'inline-flex min-h-10 items-center rounded-md border border-indigo-300 bg-white px-3 text-sm font-medium text-indigo-800 underline hover:bg-indigo-50'

export function BasisIssueRoute() {
  const { packageId = '', issueId = '' } = useParams()
  const [searchParams] = useSearchParams()
  const fromUpdateId = searchParams.get(FROM_PARAM)

  return (
    <>
      <CenterPane label={BASIS_ISSUE_PANE}>
        <div
          role="note"
          className="min-w-0 space-y-2 rounded-lg border border-amber-300 bg-amber-50 p-3 text-sm break-words text-amber-900"
        >
          <p>{BASIS_FIXED_NOTICE}</p>
          <div className="flex flex-wrap gap-2">
            {fromUpdateId && (
              <Link to={prepCardPath(packageId, fromUpdateId)} className={LINK_CLASSES}>
                {BACK_TO_PREP_CARD}
              </Link>
            )}
            <Link to={issuePath(packageId, issueId)} className={LINK_CLASSES}>
              {VIEW_CURRENT_ISSUE}
            </Link>
          </div>
        </div>
        <IssueDetail packageId={packageId} issueId={issueId} basis />
      </CenterPane>
      <RightPane label={BASIS_DRAFTS_PANE}>
        <p className="rounded-lg border border-dashed border-gray-300 bg-white p-4 text-sm text-gray-600">
          {BASIS_NO_DECISION}
        </p>
      </RightPane>
    </>
  )
}
