import type { ReactNode } from 'react'
import type { UseQueryResult } from '@tanstack/react-query'
import type { Post, PostPage } from '@/api/types'
import { Callout } from '@/components/Callout'
import { ErrorNotice, LoadingBlock } from '@/components/Feedback'
import { Pagination } from '@/components/Pagination'
import { PostRow } from '@/components/PostRow'

/** 보류함·묶이지 않은 글 공통 목록. 서버 순서 그대로 보여 주고 다시 세거나 정렬하지 않는다. */
export function PostListPanel({
  title,
  description,
  emptyText,
  query,
  onPageChange,
  renderActions,
  notice,
}: {
  title: string
  description: string
  emptyText: string
  query: UseQueryResult<PostPage>
  onPageChange: (page: number) => void
  renderActions?: (post: Post) => ReactNode
  notice?: ReactNode
}) {
  const data = query.data
  const waiting = query.isPlaceholderData
  return (
    <div className="space-y-4">
      <header className="space-y-2">
        <h2 className="text-title font-bold text-ink max-xl:text-2xl">{title}</h2>
        <Callout>{description}</Callout>
      </header>
      {notice}
      {query.isError && !data ? (
        <ErrorNotice error={query.error} onRetry={() => void query.refetch()} />
      ) : !data ? (
        <LoadingBlock />
      ) : (
        <div className="space-y-2">
          <div aria-busy={waiting} className={`divide-y divide-line ${waiting ? 'opacity-50' : ''}`}>
            {data.items.length === 0 ? (
              <p className="text-sm text-faint">{emptyText}</p>
            ) : (
              data.items.map((post) => (
                <PostRow key={post.id} post={post} actions={renderActions?.(post)} />
              ))
            )}
          </div>
          {data.total > 0 && (
            <Pagination
              page={data.page}
              size={data.size}
              total={data.total}
              onPageChange={onPageChange}
            />
          )}
        </div>
      )}
    </div>
  )
}
