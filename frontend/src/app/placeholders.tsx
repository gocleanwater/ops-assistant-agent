// 1단계 자리 표시. 다음 단계가 routes.tsx에서 라우트의 element만 이 컴포넌트들 대신 실제 화면으로 바꾼다.

import type { ReactNode } from 'react'
import { CenterPane, RightPane } from './panes'

function Empty({ children }: { children: ReactNode }) {
  return (
    <p className="rounded-lg border border-dashed border-gray-300 bg-white p-4 text-sm text-gray-500">
      {children}
    </p>
  )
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

export function IssuePlaceholder() {
  return (
    <Placeholder
      centerLabel="이슈 상세"
      centerText="이슈 상세가 여기에 보입니다"
      rightLabel="초안과 승인"
      rightText="티켓·확인 질문 초안과 승인이 여기에 보입니다"
    />
  )
}

export function HoldsPlaceholder() {
  return (
    <Placeholder
      centerLabel="보류함"
      centerText="보류함이 여기에 보입니다"
      rightLabel="초안과 승인"
      rightText="이슈를 고르면 여기에 초안과 승인이 보입니다"
    />
  )
}

export function UngroupedPlaceholder() {
  return (
    <Placeholder
      centerLabel="긴급 높음(묶이지 않음)"
      centerText="묶이지 않은 글 목록이 여기에 보입니다"
      rightLabel="초안과 승인"
      rightText="이슈를 고르면 여기에 초안과 승인이 보입니다"
    />
  )
}

export function PrepCardPlaceholder() {
  return (
    <Placeholder
      centerLabel="준비 카드"
      centerText="준비 카드가 여기에 보입니다"
      rightLabel="사전 확인 요청과 답변 템플릿"
      rightText="준비 카드 항목을 고르면 여기에 보입니다"
    />
  )
}

export function BasisIssuePlaceholder() {
  return (
    <Placeholder
      centerLabel="근거 이슈"
      centerText="근거 기준 시각의 이슈 내용이 여기에 보입니다"
      rightLabel="사전 확인 요청과 답변 템플릿"
      rightText="준비 카드 항목을 고르면 여기에 보입니다"
    />
  )
}
