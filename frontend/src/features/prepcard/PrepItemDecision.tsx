// 오른쪽 단: 고른 준비 카드 항목의 사전 확인 요청·답변 템플릿과 결정 (04-api 1.5, 기능명세서 5.4).
// 결정 UI 구조(반려 사유 검증, 즉시 잠금, 결정 상태가 바뀌면 입력 초기화)는 features/drafts를 본보기로 삼았다.

import { useEffect, useRef, useState } from 'react'
import { isApiError } from '@/api/client'
import { useDecidePrepCardItem, useMeta } from '@/api/hooks'
import type { PrepCardItem, PrepCardItemDecisionRequest } from '@/api/types'
import { DraftStatusBadge } from '@/components/Badge'
import { ErrorNotice } from '@/components/Feedback'
import { DecisionControls, type PendingAction } from '@/features/drafts/DecisionControls'
import { OTHER_REJECT_CODE } from '@/features/drafts/constants'
import { rejectBlockReason } from '@/features/drafts/decision'
import { EditableText } from '@/features/drafts/fields'
import { changedEditable, fieldText, type EditableKey } from './editable'
import { PrepItemRecord } from './PrepItemRecord'
import {
  ALREADY_DECIDED_CODE,
  ALREADY_DECIDED_ITEM_MESSAGE,
  EDITABLE_KEYS,
  FIELD_LABELS,
  NOT_REGISTERED_CODE,
} from './text'

type Notice =
  | { kind: 'alreadyDecided' }
  | { kind: 'message'; message: string }
  | { kind: 'error'; error: unknown }

/** 서버가 정한 결정 상태. 바뀌면 화면의 입력 상태를 새로 시작한다 */
function decisionKeyOf(item: PrepCardItem): string {
  return `${item.status}|${item.approval?.decidedAt ?? ''}`
}

function canDecide(item: PrepCardItem): boolean {
  return item.status === 'PENDING' || item.status === 'REJECTED'
}

/** 여러 줄로 쓰는 칸. 감시 항목만 한 줄 입력란이다 */
const SINGLE_LINE_KEYS: readonly EditableKey[] = ['watchItem']

export function PrepItemDecision({
  item,
  packageId,
  updateId,
  refetching,
}: {
  item: PrepCardItem
  packageId: string
  updateId: string
  /** 카드를 다시 불러오는 중이면 결정 버튼을 잠근다 */
  refetching: boolean
}) {
  const decide = useDecidePrepCardItem(packageId, updateId)
  const meta = useMeta()
  // 사용자가 손댄 칸만 담는다. 손대지 않은 칸은 늘 서버 값을 따른다.
  const [edits, setEdits] = useState<Partial<Record<EditableKey, string>>>({})
  const [notice, setNotice] = useState<Notice | null>(null)
  const [pending, setPending] = useState<PendingAction>(null)
  /** 결정 요청을 보낸 때의 결정 상태. 같은 상태에서 또 누르면 보내지 않는다 */
  const lockedDecisionKeyRef = useRef<string | null>(null)
  const [rejectOpen, setRejectOpen] = useState(false)
  const [reasonCode, setReasonCode] = useState('')
  const [reasonText, setReasonText] = useState('')

  // 서버의 결정 상태가 바뀌면(승인, 모두 승인, 되돌리기 등) 입력과 안내를 비운다.
  // 옛 수정이 다음 승인의 editable에 실리면 안 된다. 409 이미 결정됨 안내는 결정이 보일 때까지 남긴다.
  const decisionKey = decisionKeyOf(item)
  const [seenDecisionKey, setSeenDecisionKey] = useState(decisionKey)
  if (seenDecisionKey !== decisionKey) {
    setSeenDecisionKey(decisionKey)
    setEdits({})
    setRejectOpen(false)
    setReasonCode('')
    setReasonText('')
    setNotice((prev) => (prev?.kind === 'alreadyDecided' && item.status !== 'PENDING' ? prev : null))
  }
  useEffect(() => {
    lockedDecisionKeyRef.current = null
  }, [decisionKey])

  const value = (key: EditableKey) => edits[key] ?? fieldText(item.editable, key)
  const onChange = (key: EditableKey, next: string) => setEdits((prev) => ({ ...prev, [key]: next }))
  const changed = changedEditable(item.editable, edits)
  const edited = Object.keys(changed).length > 0
  const locked = decide.isPending || refetching
  const decidable = canDecide(item)
  const rejectReasons = meta.data?.rejectReasons

  async function submit(action: 'APPROVE' | 'REJECT', request: PrepCardItemDecisionRequest) {
    // 버튼 비활성은 다음 그리기 뒤에야 반영되므로, 누르는 즉시 ref로 잠가 연타가 두 번 보내지 않게 한다.
    if (lockedDecisionKeyRef.current === decisionKey) return
    lockedDecisionKeyRef.current = decisionKey
    let succeeded = false
    setPending(action)
    setNotice(null)
    try {
      await decide.mutateAsync({ itemId: item.id, request })
      succeeded = true
      if (action === 'REJECT') {
        setRejectOpen(false)
        setReasonCode('')
        setReasonText('')
      }
    } catch (error) {
      if (isApiError(error) && error.code === ALREADY_DECIDED_CODE) {
        // 훅이 카드를 다시 불러와 승인 기록을 보여 준다
        setNotice({ kind: 'alreadyDecided' })
      } else if (isApiError(error) && error.code === NOT_REGISTERED_CODE) {
        setNotice({ kind: 'message', message: error.message })
      } else {
        setNotice({ kind: 'error', error })
      }
    } finally {
      if (!succeeded) lockedDecisionKeyRef.current = null
      setPending(null)
    }
  }

  function approve() {
    // countsVersion은 보내지 않는다(04-api 1.5: 근거 건수가 고정 값)
    void submit('APPROVE', { action: 'APPROVE', editable: changed })
  }

  function reject() {
    if (rejectBlockReason(reasonCode, reasonText) !== null) return
    void submit('REJECT', {
      action: 'REJECT',
      rejectReasonCode: reasonCode,
      rejectReasonText: reasonCode === OTHER_REJECT_CODE ? reasonText.trim() : null,
    })
  }

  return (
    <article
      aria-label={item.changeItem.title}
      className="min-w-0 space-y-3 rounded-lg border border-gray-200 bg-white p-3 break-words"
    >
      <header className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-sm font-semibold text-gray-900">{item.changeItem.title}</h3>
        <DraftStatusBadge status={item.status} />
      </header>

      {notice?.kind === 'alreadyDecided' && (
        <p role="alert" className="rounded-md border border-gray-300 bg-gray-50 p-2 text-sm text-gray-800">
          {ALREADY_DECIDED_ITEM_MESSAGE}
        </p>
      )}
      {notice?.kind === 'message' && (
        <p role="alert" className="rounded-md border border-orange-300 bg-orange-50 p-2 text-sm text-orange-900">
          {notice.message}
        </p>
      )}
      {notice?.kind === 'error' && <ErrorNotice error={notice.error} />}

      {item.approval && <PrepItemRecord approval={item.approval} rejectReasons={rejectReasons} />}

      {decidable && (
        <>
          <div className="min-w-0 space-y-3">
            {EDITABLE_KEYS.map((key) => (
              <EditableText
                key={key}
                label={FIELD_LABELS[key]}
                value={value(key)}
                onChange={(next) => onChange(key, next)}
                disabled={decide.isPending}
                multiline={!SINGLE_LINE_KEYS.includes(key)}
              />
            ))}
          </div>
          {meta.isError && rejectOpen && (
            <ErrorNotice error={meta.error} onRetry={() => void meta.refetch()} />
          )}
          <DecisionControls
            edited={edited}
            locked={locked}
            pending={pending}
            onApprove={approve}
            rejectOpen={rejectOpen}
            onRejectOpenChange={setRejectOpen}
            rejectReasons={rejectReasons}
            reasonCode={reasonCode}
            onReasonCodeChange={setReasonCode}
            reasonText={reasonText}
            onReasonTextChange={setReasonText}
            onRejectConfirm={reject}
          />
        </>
      )}
    </article>
  )
}
