import { useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { issuePath } from '@/app/paths'
import type { Post } from '@/api/types'
import { Button } from '@/components/Button'
import { Callout } from '@/components/Callout'
import { MoveDialog } from './MoveDialog'
import type { MoveResult } from './moveResult'
import { useT } from '@/i18n'

export interface MoveFlow {
  /** 목록 위에 둘 결과 한 줄 (없으면 null) */
  notice: ReactNode
  /** 화면 맨 아래에 둘 창 (닫혀 있으면 null) */
  dialog: ReactNode
  /** 글 한 줄 오른쪽에 둘 "옮기기" 버튼 */
  moveButton: (post: Post) => ReactNode
}

/**
 * "옮기기" 버튼 → 창 → 결과 한 줄을 한 곳에서 맡는다.
 * 창과 결과 한 줄은 글 줄 밖(화면 쪽)에 둔다. 옮기면 그 글 줄이 사라지기 때문이다.
 */
export function useMoveFlow(packageId: string, allowClose: boolean): MoveFlow {
  const t = useT()
  const [moving, setMoving] = useState<Post | null>(null)
  const [result, setResult] = useState<MoveResult | null>(null)

  return {
    notice: result && (
      <Callout tone="green" role="status" className="flex flex-wrap items-center gap-2">
        <span className="break-words">{result.message}</span>
        {result.issueId && (
          <Link className="font-medium text-accent underline underline-offset-2" to={issuePath(packageId, result.issueId)}>
            {t('holds.openIssueLink')}
          </Link>
        )}
      </Callout>
    ),
    dialog: moving && (
      <MoveDialog
        key={moving.id}
        packageId={packageId}
        post={moving}
        allowClose={allowClose}
        onClose={() => setMoving(null)}
        onMoved={setResult}
      />
    ),
    moveButton: (post) => (
      <Button size="sm" aria-label={t('holds.moveButtonAria', { id: post.id })} onClick={() => setMoving(post)}>
        {t('holds.moveButtonLabel')}
      </Button>
    ),
  }
}
