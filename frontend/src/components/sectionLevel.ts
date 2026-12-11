// Section 구역 이름의 제목 단계. 컴포넌트 파일과 나눠 둔다(빠른 새로 고침 규칙).

import { createContext } from 'react'

export type SectionHeading = 'h2' | 'h3'

/**
 * 기본은 h2(화면 제목 h1 바로 아래). 근거 이슈 화면처럼 h1 아래에 이슈 제목(h2)이 따로 있으면
 * 그 안의 구역들을 h3로 내린다.
 */
export const SectionLevelContext = createContext<SectionHeading>('h2')
