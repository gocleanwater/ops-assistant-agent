// 근거 이슈 라우트 (SC-5 ④): 준비 카드가 근거로 인용한 이슈를 근거 기준 시각(고정 데이터)으로 본다.
// 돌아갈 준비 카드는 ?from=<updateId>로 넘겨받는다. 없으면 뒤로 링크는 준비 카드 목록으로 간다.

import { Link, useParams, useSearchParams } from 'react-router-dom'
import { PageRegion } from '@/app/panes'
import { Page } from '@/components/Page'
import { Callout } from '@/components/Callout'
import { issuePath, prepCardPath, prepCardsPath } from '@/app/paths'
import { IssueDetail } from '@/features/issue/IssueDetail'
import {
  BACK_TO_PREP_CARD,
  BACK_TO_PREP_CARDS,
  BASIS_FIXED_NOTICE,
  BASIS_ISSUE_REGION,
  BASIS_NO_DECISION,
  FROM_PARAM,
  VIEW_CURRENT_ISSUE,
} from './text'

export function BasisIssueRoute() {
  const { packageId = '', issueId = '' } = useParams()
  const [searchParams] = useSearchParams()
  const fromUpdateId = searchParams.get(FROM_PARAM)

  return (
    <Page
      title={BASIS_ISSUE_REGION}
      back={
        fromUpdateId
          ? { to: prepCardPath(packageId, fromUpdateId), label: BACK_TO_PREP_CARD }
          : { to: prepCardsPath(packageId), label: BACK_TO_PREP_CARDS }
      }
    >
      <PageRegion label={BASIS_ISSUE_REGION}>
        <Callout role="note" className="min-w-0 space-y-1">
          <p>{BASIS_FIXED_NOTICE}</p>
          <p>{BASIS_NO_DECISION}</p>
          <p>
            <Link
              to={issuePath(packageId, issueId)}
              className="font-medium text-accent underline underline-offset-2"
            >
              {VIEW_CURRENT_ISSUE}
            </Link>
          </p>
        </Callout>
        <IssueDetail packageId={packageId} issueId={issueId} basis />
      </PageRegion>
    </Page>
  )
}
