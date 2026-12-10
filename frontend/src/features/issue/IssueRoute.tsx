import { useParams } from 'react-router-dom'
import { CenterPane, RightPane } from '@/app/panes'
import { DraftsPanel } from '@/features/drafts/DraftsPanel'
import { IssueDetail } from './IssueDetail'

/** 이슈 라우트: 가운데에 이슈 상세, 오른쪽에 초안과 승인 */
export function IssueRoute() {
  const { packageId = '', issueId = '' } = useParams()
  return (
    <>
      <CenterPane label="이슈 상세">
        <IssueDetail packageId={packageId} issueId={issueId} />
      </CenterPane>
      <RightPane label="초안과 승인">
        <DraftsPanel packageId={packageId} issueId={issueId} />
      </RightPane>
    </>
  )
}
