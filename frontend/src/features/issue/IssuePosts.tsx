import { useRef, useState, type ReactNode } from 'react'
import { useIssuePosts } from '@/api/hooks'
import type { Post } from '@/api/types'
import { Button } from '@/components/Button'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { Pagination } from '@/components/Pagination'
import { PostRow } from '@/components/PostRow'
import { Section } from '@/components/Section'
import { useRetreatEmptyPage } from '@/lib/useRetreatEmptyPage'
import {
  NO_POSTS,
  POSTS_LOADING,
  POST_PAGE_SIZE,
  SECTION_POSTS,
  SHOW_ALL,
  boundPostsTitle,
  filterNotice,
} from './text'

type IssuePostsProps = {
  issueId: string
  missingInfoKey: string | null
  missingLabel: string | null
  onClearFilter: () => void
  renderPostActions?: (post: Post) => ReactNode
  sectionRef?: React.RefObject<HTMLDivElement | null>
  /** 'basis'면 고정 데이터의 초기 소속으로 목록을 만든다(근거 기준 보기, 04-api 1.3) */
  at?: 'basis'
}

/**
 * 묶인 글 목록 (5.3의 7번). 서버가 준 순서와 total을 그대로 보여 준다.
 * 이슈나 필터가 바뀌면 목록을 새로 만든다. 그래야 앞 범위의 응답(건수·글)이
 * 자리 채움(keepPreviousData)으로 남아 보이지 않고, 쪽도 0으로 돌아간다.
 * 같은 범위 안에서 쪽만 바꿀 때는 앞 쪽을 흐리게 남긴다.
 */
export function IssuePosts(props: IssuePostsProps) {
  const scope = `${props.issueId}|${props.missingInfoKey ?? ''}|${props.at ?? ''}`
  return <ScopedIssuePosts key={scope} {...props} />
}

function ScopedIssuePosts({
  issueId,
  missingInfoKey,
  missingLabel,
  onClearFilter,
  renderPostActions,
  sectionRef,
  at,
}: IssuePostsProps) {
  const [page, setPage] = useState(0)

  const posts = useIssuePosts(issueId, {
    page,
    size: POST_PAGE_SIZE,
    ...(missingInfoKey ? { missingInfoKey } : {}),
    ...(at ? { at } : {}),
  })
  // 마지막 쪽의 마지막 글을 옮겨 쪽이 비면 앞 쪽으로 돌아간다
  useRetreatEmptyPage(page, setPage, posts.data, posts.isPlaceholderData)
  const localRef = useRef<HTMLDivElement>(null)
  const ref = sectionRef ?? localRef

  const data = posts.data
  const waiting = posts.isPlaceholderData

  return (
    <div ref={ref} className="scroll-mt-2">
      <Section title={data ? boundPostsTitle(data.total) : SECTION_POSTS}>
        {missingInfoKey && (
          <div className="mb-2 flex flex-wrap items-center gap-2 text-sm text-ink">
            <span>{filterNotice(missingLabel ?? missingInfoKey)}</span>
            <Button onClick={onClearFilter}>{SHOW_ALL}</Button>
          </div>
        )}
        {posts.isError && !data ? (
          <ErrorNotice error={posts.error} onRetry={() => void posts.refetch()} />
        ) : !data ? (
          <LoadingBlock />
        ) : (
          <div className="space-y-2">
            {waiting && (
              <p role="status" className="text-xs text-sub">
                {POSTS_LOADING}
              </p>
            )}
            <div
              aria-busy={waiting}
              className={`divide-y divide-line ${waiting ? 'opacity-50' : ''}`}
            >
              {data.items.length === 0 ? (
                <p className="text-sm text-faint">{NO_POSTS}</p>
              ) : (
                data.items.map((post) => (
                  <PostRow key={post.id} post={post} actions={renderPostActions?.(post)} />
                ))
              )}
            </div>
            <Pagination
              page={data.page}
              size={data.size}
              total={data.total}
              onPageChange={setPage}
            />
          </div>
        )}
      </Section>
    </div>
  )
}
