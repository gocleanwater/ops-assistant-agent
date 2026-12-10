// 초안 한 장: 머리(종류·상태), 기록, 칸들, 결정. 04-api 1.4, 기능명세서 4.4·5.5

import { useEffect, useRef, useState } from 'react'
import { isApiError } from '@/api/client'
import { useDecideDraft, useDraft, useMeta } from '@/api/hooks'
import type { ChannelCounts, DecisionRequest, Draft, DraftRef } from '@/api/types'
import { DraftStatusBadge } from '@/components/Badge'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { draftKindLabel } from '@/lib/labels'
import { ApprovalRecord } from './ApprovalRecord'
import {
  ALREADY_DECIDED_CODE,
  ALREADY_DECIDED_MESSAGE,
  COUNTS_CHANGED_CODE,
  COUNTS_CHANGED_MESSAGE,
  OTHER_REJECT_CODE,
} from './constants'
import { changedFields, rejectBlockReason } from './decision'
import { DecisionControls, type PendingAction } from './DecisionControls'
import { QuestionFields } from './QuestionFields'
import { TicketFields } from './TicketFields'

type Notice =
  | { kind: 'countsChanged'; message: string }
  | { kind: 'alreadyDecided' }
  | { kind: 'error'; error: unknown }

/** 서버가 정한 결정 상태. 바뀌면 화면의 입력 상태를 새로 시작한다 */
function decisionKeyOf(draft: Draft): string {
  return `${draft.status}|${draft.approval?.decidedAt ?? ''}`
}

function canDecide(draft: Draft): boolean {
  return draft.status === 'PENDING' || draft.status === 'REJECTED'
}

export function DraftCard({
  draftRef,
  packageId,
  issueId,
  currentChannelCounts,
}: {
  draftRef: DraftRef
  packageId: string
  issueId: string
  currentChannelCounts: ChannelCounts | undefined
}) {
  const query = useDraft(draftRef.id)
  const draft = query.data
  const title = draftKindLabel(draftRef.kind)

  return (
    <article
      aria-label={title}
      className="min-w-0 space-y-3 rounded-lg border border-gray-200 bg-white p-3 break-words"
    >
      <header className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-sm font-semibold text-gray-900">{title}</h3>
        <DraftStatusBadge status={draft?.status ?? draftRef.status} />
      </header>
      {query.isError && (
        <ErrorNotice error={query.error} onRetry={() => void query.refetch()} />
      )}
      {!draft && query.isPending && <LoadingBlock />}
      {draft && (
        // draft.id가 바뀌면 입력 상태를 처음부터 다시 만든다
        <DraftBody
          key={draft.id}
          draft={draft}
          packageId={packageId}
          issueId={issueId}
          refetching={query.isFetching}
          currentChannelCounts={currentChannelCounts}
        />
      )}
    </article>
  )
}

function DraftBody({
  draft,
  packageId,
  issueId,
  refetching,
  currentChannelCounts,
}: {
  draft: Draft
  packageId: string
  issueId: string
  refetching: boolean
  currentChannelCounts: ChannelCounts | undefined
}) {
  const decide = useDecideDraft(packageId)
  const meta = useMeta()
  // 사용자가 손댄 칸만 담는다. 손대지 않은 칸은 늘 서버 값을 따른다.
  const [edits, setEdits] = useState<Record<string, string>>({})
  const [notice, setNotice] = useState<Notice | null>(null)
  const [pending, setPending] = useState<PendingAction>(null)
  /** 결정 요청을 보낸 때의 결정 상태. 같은 상태에서 또 누르면 보내지 않는다 */
  const lockedDecisionKeyRef = useRef<string | null>(null)
  const [rejectOpen, setRejectOpen] = useState(false)
  const [reasonCode, setReasonCode] = useState('')
  const [reasonText, setReasonText] = useState('')

  // 서버의 결정 상태(상태·결정 시각)가 바뀌면 입력과 안내를 비운다.
  // 예: "처음으로 되돌리기"로 승인됨 → 승인 대기가 되면 처음 방문한 화면과 같아야 하고(4.6),
  // 옛 수정이 다음 승인의 editable에 실리면 안 된다(04-api 1.4).
  // 다만 409 이미 결정됨 안내는 그 결정을 다시 불러와 보여 줄 때까지 남긴다.
  const decisionKey = decisionKeyOf(draft)
  const [seenDecisionKey, setSeenDecisionKey] = useState(decisionKey)
  if (seenDecisionKey !== decisionKey) {
    setSeenDecisionKey(decisionKey)
    setEdits({})
    setRejectOpen(false)
    setReasonCode('')
    setReasonText('')
    setNotice((prev) => (prev?.kind === 'alreadyDecided' && draft.status !== 'PENDING' ? prev : null))
  }
  // 결정 상태가 바뀌어 화면에 반영되면 연타 잠금을 푼다(예: 되돌리기로 다시 승인 대기가 된 경우)
  useEffect(() => {
    lockedDecisionKeyRef.current = null
  }, [decisionKey])

  const original = draft.editable as unknown as Record<string, unknown>
  const value = (key: string) => edits[key] ?? String(original[key] ?? '')
  const onChange = (key: string, next: string) => setEdits((prev) => ({ ...prev, [key]: next }))
  const changed = changedFields(original, edits)
  const edited = Object.keys(changed).length > 0
  // 다시 불러오는 동안에는 옛 countsVersion으로 보내지 않게 잠근다
  const locked = decide.isPending || refetching
  const decidable = canDecide(draft)
  const rejectReasons = meta.data?.rejectReasons

  async function submit(action: 'APPROVE' | 'REJECT', request: DecisionRequest) {
    // 버튼 비활성은 다음 그리기 뒤에야 반영되므로, 누르는 즉시 ref로 잠가 연타가 두 번 보내지 않게 한다.
    // 성공하면 서버의 결정 상태가 바뀌어 화면에 반영될 때까지 잠금을 풀지 않는다(아래 effect가 푼다).
    if (lockedDecisionKeyRef.current === decisionKey) return
    lockedDecisionKeyRef.current = decisionKey
    let succeeded = false
    setPending(action)
    // 건수 변경 안내는 다음 결정이 성공할 때까지 남긴다
    setNotice((prev) => (prev?.kind === 'countsChanged' ? prev : null))
    try {
      await decide.mutateAsync({ draftId: draft.id, issueId, request })
      succeeded = true
      setNotice(null)
      if (action === 'REJECT') {
        setRejectOpen(false)
        setReasonCode('')
        setReasonText('')
      }
    } catch (error) {
      if (isApiError(error) && error.code === COUNTS_CHANGED_CODE) {
        // 훅이 초안과 이슈를 다시 불러온다. 입력 내용은 그대로 둔다.
        setNotice({ kind: 'countsChanged', message: error.message || COUNTS_CHANGED_MESSAGE })
      } else if (isApiError(error) && error.code === ALREADY_DECIDED_CODE) {
        // 훅이 초안·이슈·타임라인을 다시 불러와 승인 기록과 최신 상태를 보여 준다
        setNotice({ kind: 'alreadyDecided' })
      } else {
        setNotice({ kind: 'error', error })
      }
    } finally {
      if (!succeeded) lockedDecisionKeyRef.current = null
      setPending(null)
    }
  }

  function approve() {
    void submit('APPROVE', {
      action: 'APPROVE',
      editable: changed,
      countsVersion: draft.countsVersion,
    })
  }

  function reject() {
    if (rejectBlockReason(reasonCode, reasonText) !== null) return
    void submit('REJECT', {
      action: 'REJECT',
      countsVersion: draft.countsVersion,
      rejectReasonCode: reasonCode,
      rejectReasonText: reasonCode === OTHER_REJECT_CODE ? reasonText.trim() : null,
    })
  }

  return (
    <div className="min-w-0 space-y-3">
      {notice?.kind === 'countsChanged' && (
        <p
          role="alert"
          className="rounded-md border border-orange-300 bg-orange-50 p-2 text-sm font-semibold text-orange-900"
        >
          {notice.message}
        </p>
      )}
      {notice?.kind === 'alreadyDecided' && (
        <p role="alert" className="rounded-md border border-gray-300 bg-gray-50 p-2 text-sm text-gray-800">
          {ALREADY_DECIDED_MESSAGE}
        </p>
      )}
      {notice?.kind === 'error' && <ErrorNotice error={notice.error} />}

      {draft.approval && (
        <ApprovalRecord
          kind={draft.kind}
          approval={draft.approval}
          currentChannelCounts={currentChannelCounts}
          rejectReasons={rejectReasons}
        />
      )}

      {decidable && (
        <>
          {draft.kind === 'TICKET' ? (
            <TicketFields draft={draft} value={value} onChange={onChange} disabled={decide.isPending} />
          ) : (
            <QuestionFields draft={draft} value={value} onChange={onChange} disabled={decide.isPending} />
          )}
          {meta.isError && rejectOpen && <ErrorNotice error={meta.error} onRetry={() => void meta.refetch()} />}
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
    </div>
  )
}
