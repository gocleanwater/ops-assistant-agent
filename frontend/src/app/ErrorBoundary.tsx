// 화면을 그리다가 난 오류를 잡는다. 없으면 오류 하나에 앱 전체가 빈 화면이 된다.
// 앱 뿌리(main.tsx)를 감싼다. Router·QueryClient 밖에서도 그려지도록 다른 부품에 기대지 않는다.

import { Component, type ErrorInfo, type ReactNode } from 'react'

export const RENDER_ERROR_MESSAGE = '화면을 그리는 중 문제가 생겼습니다. 다시 불러와 주세요.'
export const RELOAD_LABEL = '다시 불러오기'

interface Props {
  children: ReactNode
  /** "다시 불러오기"를 눌렀을 때 할 일. 기본은 페이지 새로 고침 */
  onReload?: () => void
}

interface State {
  failed: boolean
}

export class ErrorBoundary extends Component<Props, State> {
  state: State = { failed: false }

  static getDerivedStateFromError(): State {
    return { failed: true }
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('화면 오류', error, info.componentStack)
  }

  render() {
    if (!this.state.failed) return this.props.children
    const reload = this.props.onReload ?? (() => window.location.reload())
    return (
      <div role="alert" className="mx-auto max-w-md space-y-4 px-6 py-16 text-center text-ink">
        <p className="text-sm break-words">{RENDER_ERROR_MESSAGE}</p>
        <button
          type="button"
          onClick={reload}
          className="inline-flex min-h-10 items-center rounded-md bg-primary px-4 text-sm font-medium text-on-primary hover:bg-primary-hover"
        >
          {RELOAD_LABEL}
        </button>
      </div>
    )
  }
}
