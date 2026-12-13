import { createContext, useContext } from 'react'
import { DEFAULT_LANGUAGE, type Language } from './languages'
import { createTranslate, type Translate } from './translate'

export interface LanguageContextValue {
  language: Language
  setLanguage: (language: Language) => void
  t: Translate
}

/** LanguageProvider 밖(부품만 그리는 테스트 등)에서는 한국어로 그린다 */
export const LanguageContext = createContext<LanguageContextValue>({
  language: DEFAULT_LANGUAGE,
  setLanguage: () => {},
  t: createTranslate(DEFAULT_LANGUAGE),
})

/** 지금 화면 언어의 문구 꺼내기 함수 */
export function useT(): Translate {
  return useContext(LanguageContext).t
}

/** 지금 화면 언어와 바꾸는 함수 */
export function useLanguage(): Pick<LanguageContextValue, 'language' | 'setLanguage'> {
  const { language, setLanguage } = useContext(LanguageContext)
  return { language, setLanguage }
}
