// 근거 이슈 라우트 (SC-5 ④): 준비 카드가 근거로 인용한 이슈를 근거 기준 시각(고정 데이터)으로 본다.
// 돌아갈 준비 카드는 ?from=<updateId>로 넘겨받는다. 없으면 뒤로 링크는 준비 카드 목록으로 간다.

import { Link, useParams, useSearchParams } from 'react-router-dom'
import { PageRegion } from '@/app/panes'
import { Page } from '@/components/Page'
import { Callout } from '@/components/Callout'
import { issuePath, prepCardPath, prepCardsPath } from '@/app/paths'
import { IssueDetail } from '@/features/issue/IssueDetail'
import { FROM_PARAM } from './text'
import { useT } from '@/i18n'

export function BasisIssueRoute() {
  const t = useT()
  const { packageId = '', issueId = '' } = useParams()
  const [searchParams] = useSearchParams()
  const fromUpdateId = searchParams.get(FROM_PARAM)

  return (
    <Page
      title={t('prep.basisIssueRegion')}
      back={
        fromUpdateId
          ? { to: prepCardPath(packageId, fromUpdateId), label: t('prep.backToPrepCard') }
          : { to: prepCardsPath(packageId), label: t('prep.backToPrepCards') }
      }
    >
      <PageRegion label={t('prep.basisIssueRegion')}>
        <Callout role="note" className="min-w-0 space-y-1">
          <p>{t('prep.basisFixedNotice')}</p>
          <p>{t('prep.basisNoDecision')}</p>
          <p>
            <Link
              to={issuePath(packageId, issueId)}
              className="font-medium text-accent underline underline-offset-2"
            >
              {t('prep.viewCurrentIssue')}
            </Link>
          </p>
        </Callout>
        <IssueDetail packageId={packageId} issueId={issueId} basis />
      </PageRegion>
    </Page>
  )
}
