import { useMeta } from '@/api/hooks'
import { useT } from '@/i18n'

/**
 * 위쪽 안내 문구 띠 (NFR-02). meta가 오면 서버 문장을, 기다리는 중이거나 실패하면 같은 뜻의 기본 문장을 쓴다.
 * 모든 화면 맨 위에 있어야 하므로 "/"의 대기·실패 화면에서도 쓴다.
 */
export function SiteBanner() {
  const t = useT()
  const meta = useMeta()
  return (
    <p className="border-b border-line bg-tag-yellow-bg px-4 py-1.5 text-xs leading-[1.4] break-words text-tag-yellow-fg lg:px-10">
      {meta.data?.banner ?? t('common.defaultBanner')}
    </p>
  )
}
