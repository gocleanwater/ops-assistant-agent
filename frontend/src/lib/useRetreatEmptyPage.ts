/**
 * 마지막 쪽의 글을 다 옮겨 쪽이 비면(items가 비었는데 total이 남음) 앞 쪽으로 돌아간다.
 * 자리 채움(placeholder) 응답은 새 쪽의 진짜 응답이 아니므로 무시한다.
 * 렌더 중에 상태를 맞추는 방식이라 effect가 필요 없다.
 */
export function useRetreatEmptyPage(
  page: number,
  setPage: (page: number) => void,
  response: { items: unknown[]; total: number } | undefined,
  isPlaceholderData: boolean,
) {
  const emptyPage =
    !!response && !isPlaceholderData && response.items.length === 0 && response.total > 0
  if (emptyPage && page > 0) setPage(page - 1)
}
