import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { useHolds } from '@/api/hooks'
import { CenterPane, RightPane } from '@/app/panes'
import {
  HOLDS_DESCRIPTION,
  HOLDS_EMPTY,
  HOLDS_RIGHT_LABEL,
  HOLDS_RIGHT_TEXT,
  HOLDS_TITLE,
} from './constants'
import { PostListPanel } from './PostListPanel'
import { useMoveFlow } from './useMoveFlow'

/** 보류함 라우트: 가운데에 보류 글 목록과 "옮기기", 오른쪽에 짧은 안내 */
export function HoldsRoute() {
  const { packageId = '' } = useParams()
  const [page, setPage] = useState(0)
  const holds = useHolds(packageId, page)
  const flow = useMoveFlow(packageId, true)

  // 마지막 쪽의 글을 다 옮겨 쪽이 비면 앞 쪽으로 돌아간다
  const emptyPage = holds.data && !holds.isPlaceholderData && holds.data.items.length === 0 && holds.data.total > 0
  useEffect(() => {
    if (emptyPage && page > 0) setPage(page - 1)
  }, [emptyPage, page])

  return (
    <>
      <CenterPane label={HOLDS_TITLE}>
        <PostListPanel
          title={HOLDS_TITLE}
          description={HOLDS_DESCRIPTION}
          emptyText={HOLDS_EMPTY}
          query={holds}
          onPageChange={setPage}
          renderActions={flow.moveButton}
          notice={flow.notice}
        />
        {flow.dialog}
      </CenterPane>
      <RightPane label={HOLDS_RIGHT_LABEL}>
        <p className="rounded-lg border border-dashed border-gray-300 bg-white p-4 text-sm text-gray-600">
          {HOLDS_RIGHT_TEXT}
        </p>
      </RightPane>
    </>
  )
}
