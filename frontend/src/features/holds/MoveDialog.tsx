import { useId, useRef, useState } from 'react'
import { isApiError } from '@/api/client'
import { useIssueOptions, useMovePost } from '@/api/hooks'
import type { Post } from '@/api/types'
import { Badge } from '@/components/Badge'
import { Button } from '@/components/Button'
import { Callout } from '@/components/Callout'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { Modal } from '@/components/Modal'
import {
  CANCEL_LABEL,
  CONFIRM_LABEL,
  CURRENT_ISSUE_NOTE,
  EMPTY_ISSUE_NOTE,
  ISSUE_LIST_EMPTY,
  ISSUE_LIST_LABEL,
  MOVE_DIALOG_TITLE,
  MOVE_FAILED_MESSAGE,
  MOVE_TARGET,
  NEW_ISSUE_LABEL,
  NEW_ISSUE_TITLE_HINT,
  NEW_ISSUE_TITLE_LABEL,
  NEW_ISSUE_TITLE_MAX,
  NEW_ISSUE_TITLE_MISSING,
  OTHER_DESCRIPTION,
  OTHER_LABEL,
  SENDING_LABEL,
  VISITOR_ISSUE_NOTE,
} from './constants'
import { buildMoveRequest, validNewTitle, type MoveChoice } from './moveChoice'
import {
  CLOSED_AS_OTHER_TEXT,
  movedToIssueText,
  movedToNewIssueText,
  resultFrom,
  type MoveResult,
} from './moveResult'

const INPUT_CLASSES =
  'block w-full min-w-0 rounded-md border border-line-strong bg-surface px-2 py-1.5 text-sm text-ink'
const OPTION_CLASSES = 'flex min-h-10 items-start gap-2 rounded-md px-2 py-1.5 text-sm hover:bg-hover'

/**
 * 글 옮기기 창 (기능명세서 5.3 7번). 이슈를 고르거나, 새 이슈로 빼거나, (보류함에서만) 그 외로 닫는다.
 * 요청 중에는 확정 버튼을 즉시 잠그고 창이 닫히지 않는다. 실패하면 서버 message를 창 안에 보여 준다.
 */
export function MoveDialog({
  packageId,
  post,
  allowClose,
  onClose,
  onMoved,
}: {
  packageId: string
  post: Post
  /** "그 외로 닫기"를 보여 줄지(보류함에서만 true) */
  allowClose: boolean
  onClose: () => void
  /** 옮기기에 성공했을 때 결과 한 줄을 받는다. 이어서 창은 닫힌다 */
  onMoved?: (result: MoveResult) => void
}) {
  const groupName = useId()
  const titleId = useId()
  const titleHintId = useId()
  const options = useIssueOptions(packageId, true)
  const move = useMovePost(packageId)
  const [choice, setChoice] = useState<MoveChoice | null>(null)
  const [rawTitle, setRawTitle] = useState('')
  // 상태 갱신은 다음 그리기에야 반영되므로, 연타를 막으려고 동기적으로 쓰는 잠금
  const submitting = useRef(false)

  const request = buildMoveRequest(choice, rawTitle)
  const pending = move.isPending
  const titleMissing = choice?.kind === MOVE_TARGET.NEW_ISSUE && validNewTitle(rawTitle) === null

  const select = (next: MoveChoice) => {
    setChoice(next)
    if (move.isError) move.reset()
  }

  const confirm = () => {
    if (submitting.current || !request || !choice) return
    submitting.current = true
    move.mutate(
      { postId: post.id, request },
      {
        onSuccess: (response) => {
          let message = CLOSED_AS_OTHER_TEXT
          if (request.target === MOVE_TARGET.ISSUE) {
            const found = options.data?.items.find((item) => item.id === request.issueId)
            message = movedToIssueText(found?.title ?? request.issueId)
          } else if (request.target === MOVE_TARGET.NEW_ISSUE) {
            message = movedToNewIssueText(request.title)
          }
          onMoved?.(resultFrom(message, response))
          onClose()
        },
        onSettled: () => {
          submitting.current = false
        },
      },
    )
  }

  const items = options.data?.items ?? []

  return (
    <Modal title={MOVE_DIALOG_TITLE} open onClose={onClose} dismissible={!pending}>
      <div className="min-w-0 space-y-3">
        <fieldset className="min-w-0 space-y-2" disabled={pending}>
          <legend className="mb-1 text-xs text-sub">{ISSUE_LIST_LABEL}</legend>
          {options.isError ? (
            <ErrorNotice error={options.error} onRetry={() => void options.refetch()} />
          ) : !options.data ? (
            <LoadingBlock />
          ) : items.length === 0 ? (
            <p className="text-sm text-faint">{ISSUE_LIST_EMPTY}</p>
          ) : (
            items.map((item) => {
              const current = item.id === post.issueId
              return (
                <label key={item.id} className={`${OPTION_CLASSES} ${current ? 'bg-field text-sub' : 'text-ink'}`}>
                  <input
                    type="radio"
                    name={groupName}
                    className="mt-0.5 h-4 w-4 shrink-0"
                    disabled={current}
                    checked={choice?.kind === MOVE_TARGET.ISSUE && choice.issueId === item.id}
                    onChange={() => select({ kind: MOVE_TARGET.ISSUE, issueId: item.id })}
                  />
                  <span className="flex min-w-0 flex-1 flex-wrap items-center gap-1.5 break-words">
                    <span>{item.title}</span>
                    {item.origin === 'VISITOR' && <Badge tone="info">{VISITOR_ISSUE_NOTE}</Badge>}
                    {item.empty && <Badge>{EMPTY_ISSUE_NOTE}</Badge>}
                    {current && <Badge>{CURRENT_ISSUE_NOTE}</Badge>}
                  </span>
                </label>
              )
            })
          )}

          <label className={`${OPTION_CLASSES} text-ink`}>
            <input
              type="radio"
              name={groupName}
              className="mt-0.5 h-4 w-4 shrink-0"
              checked={choice?.kind === MOVE_TARGET.NEW_ISSUE}
              onChange={() => select({ kind: MOVE_TARGET.NEW_ISSUE })}
            />
            <span>{NEW_ISSUE_LABEL}</span>
          </label>
          {choice?.kind === MOVE_TARGET.NEW_ISSUE && (
            <div className="space-y-1 pl-6">
              <label htmlFor={titleId} className="block text-xs text-sub">
                {NEW_ISSUE_TITLE_LABEL}
              </label>
              <input
                id={titleId}
                type="text"
                maxLength={NEW_ISSUE_TITLE_MAX}
                value={rawTitle}
                aria-describedby={titleHintId}
                onChange={(e) => {
                  setRawTitle(e.target.value)
                  if (move.isError) move.reset()
                }}
                className={INPUT_CLASSES}
              />
              <p id={titleHintId} className="text-xs text-sub">
                <span>{NEW_ISSUE_TITLE_HINT}</span>
                {titleMissing && <span className="ml-2 text-danger">{NEW_ISSUE_TITLE_MISSING}</span>}
              </p>
            </div>
          )}

          {allowClose && (
            <label className={`${OPTION_CLASSES} text-ink`}>
              <input
                type="radio"
                name={groupName}
                className="mt-0.5 h-4 w-4 shrink-0"
                checked={choice?.kind === MOVE_TARGET.OTHER}
                onChange={() => select({ kind: MOVE_TARGET.OTHER })}
              />
              <span className="min-w-0 space-y-0.5 break-words">
                <span className="block">{OTHER_LABEL}</span>
                <span className="block text-xs text-sub">{OTHER_DESCRIPTION}</span>
              </span>
            </label>
          )}
        </fieldset>

        {move.isError && (
          <Callout tone="red" role="alert">
            {isApiError(move.error) ? move.error.message : MOVE_FAILED_MESSAGE}
          </Callout>
        )}

        <div className="flex flex-wrap justify-end gap-2 pt-2">
          <Button disabled={pending} onClick={onClose}>
            {CANCEL_LABEL}
          </Button>
          <Button variant="primary" disabled={pending || request === null} onClick={confirm}>
            {pending ? SENDING_LABEL : CONFIRM_LABEL}
          </Button>
        </div>
      </div>
    </Modal>
  )
}
