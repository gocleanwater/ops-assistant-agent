import type { Lang, PostSummary } from '@/api/types'
import { useLanguage, useT } from '@/i18n'

/**
 * 글 요약 한 줄: 화면 언어의 요약을 원문 발췌 아래에 보인다.
 * 화면 언어가 글의 언어와 같으면 "요약", 다르면 "요약 · 기계 번역"이라고 이름표를 붙인다.
 * 요약은 서버가 시드 처리 때 세 언어로 만들어 둔 글이다. 화면에서 번역하지 않는다.
 * 저장된 요약이 없으면(null) 아무것도 그리지 않는다.
 */
export function PostSummaryLine({
  summary,
  postLang,
}: {
  summary: PostSummary | null
  /** 글 원문의 언어 */
  postLang: Lang
}) {
  const t = useT()
  const { language } = useLanguage()
  const text = summary?.[language]
  if (!text) return null
  return (
    <p className="text-sm break-words text-sub">
      <span className="mr-1.5 text-xs text-faint">
        {language === postLang ? t('post.summary') : t('post.summaryTranslated')}
      </span>
      <span lang={language} data-testid="post-summary">
        {text}
      </span>
    </p>
  )
}
