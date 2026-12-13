import { LANGUAGES, LANGUAGE_NAMES, useLanguage, useT, type Language } from '@/i18n'

/**
 * 화면 언어 선택(한국어 / 日本語 / English). 메뉴 단에 있어 모든 화면에서 보인다.
 * 네이티브 select라 키보드만으로 고를 수 있다. 언어 이름은 그 언어의 글자로 적는다.
 */
export function LanguageSelect() {
  const t = useT()
  const { language, setLanguage } = useLanguage()
  return (
    <select
      aria-label={t('nav.languageSelect')}
      value={language}
      onChange={(e) => setLanguage(e.target.value as Language)}
      className="min-h-9 max-w-full rounded-md border border-line-strong bg-surface px-2 text-sm text-ink transition-colors duration-100 hover:bg-hover lg:min-h-8"
    >
      {LANGUAGES.map((code) => (
        <option key={code} value={code} lang={code}>
          {LANGUAGE_NAMES[code]}
        </option>
      ))}
    </select>
  )
}
