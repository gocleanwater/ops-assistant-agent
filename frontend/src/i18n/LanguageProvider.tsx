import { useEffect, useMemo, useState, type ReactNode } from 'react'
import { LanguageContext, type LanguageContextValue } from './context'
import { readStoredLanguage, storeLanguage, type Language } from './languages'
import { createTranslate, translate } from './translate'

/**
 * 화면 언어를 들고 있는 틀. 처음 값은 localStorage에서 읽고(없으면 한국어), 바꾸면 저장한다.
 * 문서의 lang 속성과 창 제목도 함께 맞춘다(화면 낭독기와 글꼴 선택).
 */
export function LanguageProvider({ children }: { children: ReactNode }) {
  const [language, setLanguageState] = useState<Language>(readStoredLanguage)

  useEffect(() => {
    document.documentElement.lang = language
    document.title = translate(language, 'nav.appTitle')
  }, [language])

  const value = useMemo<LanguageContextValue>(
    () => ({
      language,
      setLanguage: (next) => {
        storeLanguage(next)
        setLanguageState(next)
      },
      t: createTranslate(language),
    }),
    [language],
  )

  return <LanguageContext.Provider value={value}>{children}</LanguageContext.Provider>
}
