import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useUngrouped } from '@/api/hooks'
import { CenterPane, RightPane } from '@/app/panes'
import {
  UNGROUPED_EMPTY,
  UNGROUPED_NOTE,
  UNGROUPED_RIGHT_LABEL,
  UNGROUPED_RIGHT_TEXT,
  UNGROUPED_TITLE,
} from './constants'
import { PostListPanel } from './PostListPanel'

/** 긴급 높음(묶이지 않음) 라우트. 보기 전용이라 "옮기기"가 없다 */
export function UngroupedRoute() {
  const { packageId = '' } = useParams()
  const [page, setPage] = useState(0)
  const ungrouped = useUngrouped(packageId, page)
  return (
    <>
      <CenterPane label={UNGROUPED_TITLE}>
        <PostListPanel
          title={UNGROUPED_TITLE}
          description={UNGROUPED_NOTE}
          emptyText={UNGROUPED_EMPTY}
          query={ungrouped}
          onPageChange={setPage}
        />
      </CenterPane>
      <RightPane label={UNGROUPED_RIGHT_LABEL}>
        <p className="rounded-lg border border-dashed border-gray-300 bg-white p-4 text-sm text-gray-600">
          {UNGROUPED_RIGHT_TEXT}
        </p>
      </RightPane>
    </>
  )
}
