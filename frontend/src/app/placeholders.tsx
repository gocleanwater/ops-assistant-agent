// 이슈를 고르기 전 앱 첫 화면의 자리 표시(가운데·오른쪽 단 안내).

import type { ReactNode } from 'react'
import { CenterPane, RightPane } from './panes'

/** 비어 있음: 옅은 글자 한 줄 (DESIGN 6.10) */
function Empty({ children }: { children: ReactNode }) {
  return <p className="py-2 text-sm text-faint">{children}</p>
}

function Placeholder({
  centerLabel,
  centerText,
  rightLabel,
  rightText,
}: {
  centerLabel: string
  centerText: string
  rightLabel: string
  rightText: string
}) {
  return (
    <>
      <CenterPane label={centerLabel}>
        <Empty>{centerText}</Empty>
      </CenterPane>
      <RightPane label={rightLabel}>
        <Empty>{rightText}</Empty>
      </RightPane>
    </>
  )
}

export function NoSelectionPlaceholder() {
  return (
    <Placeholder
      centerLabel="이슈 상세"
      centerText="이슈를 고르면 여기에 상세가 보입니다"
      rightLabel="초안과 승인"
      rightText="이슈를 고르면 여기에 초안과 승인이 보입니다"
    />
  )
}
