// 사전에서 문구를 꺼내고 {name} 자리를 채운다. 화면(React) 밖에서도 쓸 수 있는 순수 함수다.

import { en } from './en'
import { ja } from './ja'
import { ko } from './ko'
import type { Language } from './languages'

export type MessageKey = keyof typeof ko
/** 한 언어의 사전. 한국어 사전과 키가 같아야 한다(빠지거나 남는 키는 타입 오류) */
export type Dictionary = Record<MessageKey, string>
export type MessageParams = Record<string, string | number>
/** 문구 꺼내기 함수. 컴포넌트는 useT()로 받고, 도우미 함수는 인자로 받는다 */
export type Translate = (key: MessageKey, params?: MessageParams) => string

export const DICTIONARIES: Record<Language, Dictionary> = { ko, ja, en }

export function translate(language: Language, key: MessageKey, params?: MessageParams): string {
  const template = DICTIONARIES[language][key]
  if (!params) return template
  // 모르는 이름은 그대로 둔다
  return template.replace(/\{(\w+)\}/g, (match, name: string) =>
    name in params ? String(params[name]) : match,
  )
}

export function createTranslate(language: Language): Translate {
  return (key, params) => translate(language, key, params)
}
