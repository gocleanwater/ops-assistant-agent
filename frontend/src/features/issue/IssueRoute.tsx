import { useParams } from 'react-router-dom'
import { CenterPane, RightPane } from '@/app/panes'
import { DraftsPanel } from '@/features/drafts/DraftsPanel'
import { useMoveFlow } from '@/features/holds/useMoveFlow'
import { IssueDetail } from './IssueDetail'

/** 이슈 라우트: 가운데에 이슈 상세, 오른쪽에 초안과 승인 */
export function IssueRoute() {
  const { packageId = '', issueId = '' } = useParams()
  return (
    <>
      <CenterPane label="이슈 상세">
        {/* 이슈가 바뀌면 옮기기 창과 결과 문구도 새로 시작한다 */}
        <IssueWithMove key={issueId} packageId={packageId} issueId={issueId} />
      </CenterPane>
      <RightPane label="초안과 승인">
        <DraftsPanel packageId={packageId} issueId={issueId} />
      </RightPane>
    </>
  )
}

/** 이슈 상세의 글 줄마다 "옮기기"를 붙인다. 이슈 상세에서는 "그 외로 닫기"가 없다 */
function IssueWithMove({ packageId, issueId }: { packageId: string; issueId: string }) {
  const flow = useMoveFlow(packageId, false)
  return (
    <>
      {flow.notice}
      <IssueDetail packageId={packageId} issueId={issueId} renderPostActions={flow.moveButton} />
      {flow.dialog}
    </>
  )
}
