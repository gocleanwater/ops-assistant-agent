import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ApiClient } from '@/api/client'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { createMockApi, type MockRunFault } from '@/api/mock/mockApi'
import { createMemoryStorage, renderApp } from '@/test/renderApp'

const PLANNED_UPDATE = '업데이트 3.3.0 (예정)'
const RELEASED_UPDATE = '업데이트 3.1.0'
const Q021_TEXT = /GLL 들어가면 튕겨요/
const Q022_TEXT = /시간 갱신 실패라고/
const POST_STEP_NAMES = ['유형 판단', '후보 검색', '묶기 판단', '이슈 갱신', '영향 판단']
const PREP_STEP_NAMES = ['릴리스 노트 읽기', '지난 이슈 찾기', '근거 고르기', '카드 만들기']
const RUN_LABEL_TEXT = '저장된 실행 재생(고정 데이터 기준)'
const DISCONNECTED = '재생이 끊겼습니다. 다시 눌러 주세요.'

let restore: (() => void) | undefined
afterEach(() => {
  restore?.()
  restore = undefined
  vi.restoreAllMocks()
})

interface OpenOptions {
  stepGapMs?: number
  runFault?: MockRunFault | null
  wrap?: (api: ApiClient) => ApiClient
}

function open({ stepGapMs = 0, runFault = null, wrap = (api) => api }: OpenOptions = {}) {
  const storage = createMemoryStorage()
  const result = renderApp(
    `/apps/${PACKAGE_ID}`,
    () => wrap(createMockApi({ latencyMs: 0, stepGapMs, storage, runFault })),
    { storage },
  )
  restore = result.restore
  return result
}

const processRegion = () => screen.getByRole('region', { name: '처리 과정' })
const pendingRegion = () => screen.getByRole('region', { name: '새 글 넣기' })

function pendingRow(text: RegExp): HTMLElement {
  const row = within(pendingRegion())
    .getAllByRole('listitem')
    .find((li) => text.test(li.textContent ?? ''))
  if (!row) throw new Error('재생 대기 글을 찾지 못했습니다')
  return row
}

const pendingButton = (text: RegExp) => within(pendingRow(text)).getByRole('button')

async function issueCard() {
  const update = await screen.findByRole('article', { name: RELEASED_UPDATE })
  return within(update).getByRole('link', { name: /타이틀 복귀 오류/ })
}

function stepLines(): string[] {
  const list = within(processRegion()).getByRole('list', { name: '처리 단계' })
  return within(list)
    .getAllByRole('listitem')
    .map((li) => li.textContent ?? '')
}

async function waitResult() {
  return within(await within(processRegion()).findByRole('group', { name: '재생 결과' }))
}

describe('새 글 넣기 재생 (SC-2 ①⑤)', () => {
  it('넣기 → 다섯 단계가 순서대로 쌓이고, 끝나면 문의 3건·다시 보기·결과 요약', async () => {
    open()
    await screen.findByRole('article', { name: RELEASED_UPDATE })
    expect(within(await issueCard()).getByText('문의 2건')).toBeInTheDocument()

    fireEvent.click(pendingButton(Q021_TEXT))

    const result = await waitResult()
    expect(within(processRegion()).getByText(RUN_LABEL_TEXT)).toBeInTheDocument()
    const lines = stepLines()
    expect(lines).toHaveLength(5)
    lines.forEach((line, index) => {
      expect(line.startsWith(`${index + 1}. ${POST_STEP_NAMES[index]} — `)).toBe(true)
    })
    expect(lines[1]).toContain("후보 이슈 3개 (비슷한 글에서: '타이틀 복귀 오류')")

    expect(result.getByText("'타이틀 복귀 오류' 이슈에 붙였습니다", { exact: false })).toBeInTheDocument()
    expect(result.getByRole('link', { name: '이슈 보기' })).toHaveAttribute(
      'href',
      `/apps/${PACKAGE_ID}/issues/ISS-001`,
    )
    expect(result.getByText(/^이유: 유료 구역\(GLL\)/)).toBeInTheDocument()

    await waitFor(async () => expect(within(await issueCard()).getByText('문의 3건')).toBeInTheDocument())
    const countLines = within(await issueCard()).getAllByRole('listitem')
    expect(countLines[0]).toHaveTextContent('JP 전 0/23 → 후 10/28 · 증가')
    expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기')
    expect(within(processRegion()).queryByText('재생 중…')).toBeNull()
  })

  it('다시 보기 → 단계가 다시 쌓이고 "이미 반영된 재생", 문의는 여전히 3건', async () => {
    open()
    await screen.findByRole('article', { name: RELEASED_UPDATE })
    fireEvent.click(pendingButton(Q021_TEXT))
    await waitResult()
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기'))

    fireEvent.click(pendingButton(Q021_TEXT))
    // 처음부터 다시 시작한다(이전 단계 목록을 비운다)
    expect(within(processRegion()).queryByRole('group', { name: '재생 결과' })).toBeNull()

    const result = await waitResult()
    expect(stepLines()).toHaveLength(5)
    expect(result.getByText('이미 반영된 재생입니다. 건수는 바뀌지 않았습니다.')).toBeInTheDocument()
    expect(within(await issueCard()).getByText('문의 3건')).toBeInTheDocument()
  })

  it('재생 중에는 다른 넣기와 릴리스 노트 등록이 잠기고, 두 번 눌러도 요청은 한 번', async () => {
    let playCalls = 0
    open({
      stepGapMs: 20,
      wrap: (api) => ({
        ...api,
        playPendingPost: (postId) => {
          playCalls += 1
          return api.playPendingPost(postId)
        },
      }),
    })
    await screen.findByRole('article', { name: RELEASED_UPDATE })
    const button = pendingButton(Q021_TEXT)
    fireEvent.click(button)
    fireEvent.click(button)

    expect(button).toBeDisabled()
    expect(pendingButton(Q022_TEXT)).toBeDisabled()
    const planned = screen.getByRole('article', { name: PLANNED_UPDATE })
    expect(within(planned).getByRole('button', { name: '릴리스 노트 등록' })).toBeDisabled()
    expect(await within(processRegion()).findByText('재생 중…')).toBeInTheDocument()

    await waitResult()
    expect(playCalls).toBe(1)
    expect(pendingButton(Q022_TEXT)).toBeEnabled()
    expect(within(planned).getByRole('button', { name: '릴리스 노트 등록' })).toBeEnabled()
  })

  it('반영 전에 끊기면 끊김 문구, 문의 2건 그대로, "다시 재생"으로 성공', async () => {
    open({ runFault: 'DISCONNECT_BEFORE_APPLY' })
    await screen.findByRole('article', { name: RELEASED_UPDATE })
    fireEvent.click(pendingButton(Q021_TEXT))

    const alert = await within(processRegion()).findByRole('alert')
    expect(alert).toHaveTextContent(DISCONNECTED)
    expect(stepLines()).toHaveLength(2)
    expect(within(await issueCard()).getByText('문의 2건')).toBeInTheDocument()
    expect(pendingButton(Q021_TEXT)).toHaveTextContent('넣기')

    fireEvent.click(within(alert).getByRole('button', { name: '다시 재생' }))
    await waitResult()
    await waitFor(async () => expect(within(await issueCard()).getByText('문의 3건')).toBeInTheDocument())
    expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기')
  })

  it('반영 뒤 끊기면 반영된 것으로 처리한다(문의 3건, 다시 보기)', async () => {
    open({ runFault: 'DISCONNECT_AFTER_APPLY' })
    await screen.findByRole('article', { name: RELEASED_UPDATE })
    fireEvent.click(pendingButton(Q021_TEXT))

    const result = await waitResult()
    expect(result.getByText('연결이 끊겼지만 결과는 반영됐습니다.')).toBeInTheDocument()
    await waitFor(async () => expect(within(await issueCard()).getByText('문의 3건')).toBeInTheDocument())
    expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기')
    expect(within(processRegion()).queryByRole('alert')).toBeNull()
  })

  it('run.failed면 서버 message를 보여 준다', async () => {
    open({ runFault: 'RUN_FAILED' })
    await screen.findByRole('article', { name: RELEASED_UPDATE })
    fireEvent.click(pendingButton(Q021_TEXT))
    const alert = await within(processRegion()).findByRole('alert')
    expect(alert).toHaveTextContent(DISCONNECTED)
    expect(within(alert).getByRole('button', { name: '다시 재생' })).toBeEnabled()
  })

  it('넣기 요청이 실패하면(404) 서버 문구와 다시 재생', async () => {
    open({
      wrap: (api) => ({
        ...api,
        playPendingPost: (postId) => api.playPendingPost(`${postId}-없음`),
      }),
    })
    await screen.findByRole('article', { name: RELEASED_UPDATE })
    fireEvent.click(pendingButton(Q021_TEXT))
    const alert = await within(processRegion()).findByRole('alert')
    expect(within(alert).getByRole('button', { name: '다시 재생' })).toBeInTheDocument()
    expect(pendingButton(Q022_TEXT)).toBeEnabled()
  })
})

describe('릴리스 노트 등록 재생', () => {
  async function clickRegister() {
    const planned = await screen.findByRole('article', { name: PLANNED_UPDATE })
    fireEvent.click(within(planned).getByRole('button', { name: '릴리스 노트 등록' }))
    return planned
  }

  const centerLabel = (container: HTMLElement) =>
    container.querySelector('[data-pane="center"]')?.getAttribute('aria-label')

  it('네 단계 → 준비 카드 경로로 이동하고 버튼이 "준비 카드" 링크로 바뀐다', async () => {
    const { container } = open()
    const planned = await clickRegister()

    await waitResult()
    const lines = stepLines()
    expect(lines).toHaveLength(4)
    lines.forEach((line, index) => {
      expect(line.startsWith(`${index + 1}. ${PREP_STEP_NAMES[index]} — `)).toBe(true)
    })
    expect(within(processRegion()).getByText(RUN_LABEL_TEXT)).toBeInTheDocument()
    await waitFor(() => expect(centerLabel(container)).toBe('준비 카드'))
    await waitFor(() =>
      expect(within(planned).getByRole('link', { name: '준비 카드' })).toHaveAttribute(
        'href',
        `/apps/${PACKAGE_ID}/updates/UPD-livly-3.3.0/prep-card`,
      ),
    )
    expect(within(planned).queryByRole('button', { name: '릴리스 노트 등록' })).toBeNull()
  })

  it('반영 전에 끊기면 끊김 문구, 등록 버튼 그대로', async () => {
    const { container } = open({ runFault: 'DISCONNECT_BEFORE_APPLY' })
    const planned = await clickRegister()
    const alert = await within(processRegion()).findByRole('alert')
    expect(alert).toHaveTextContent(DISCONNECTED)
    expect(within(planned).getByRole('button', { name: '릴리스 노트 등록' })).toBeEnabled()
    expect(centerLabel(container)).not.toBe('준비 카드')
  })

  it('반영 뒤 끊기면 등록된 것으로 보고 준비 카드로 이동', async () => {
    const { container } = open({ runFault: 'DISCONNECT_AFTER_APPLY' })
    const planned = await clickRegister()
    const result = await waitResult()
    expect(result.getByText('연결이 끊겼지만 결과는 반영됐습니다.')).toBeInTheDocument()
    await waitFor(() => expect(centerLabel(container)).toBe('준비 카드'))
    await waitFor(() => expect(within(planned).getByRole('link', { name: '준비 카드' })).toBeInTheDocument())
  })
})

describe('정리', () => {
  it('unmount 뒤 늦게 온 이벤트로 상태를 바꾸지 않고 구독을 해제한다', async () => {
    const errors = vi.spyOn(console, 'error')
    let stopped = 0
    const { unmount } = open({
      stepGapMs: 30,
      wrap: (api) => ({
        ...api,
        subscribeRun: (runId, handlers) => {
          const stop = api.subscribeRun(runId, handlers)
          return () => {
            stopped += 1
            stop()
          }
        },
      }),
    })
    await screen.findByRole('article', { name: RELEASED_UPDATE })
    fireEvent.click(pendingButton(Q021_TEXT))
    await within(processRegion()).findByText(RUN_LABEL_TEXT)
    unmount()
    expect(stopped).toBe(1)
    await act(() => new Promise((resolve) => setTimeout(resolve, 250)))
    expect(errors).not.toHaveBeenCalled()
  })

  it('처음으로 되돌리기 뒤에는 처리 과정 영역을 비운다', async () => {
    open()
    await screen.findByRole('article', { name: RELEASED_UPDATE })
    fireEvent.click(pendingButton(Q021_TEXT))
    await waitResult()
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기'))

    fireEvent.click(screen.getByRole('button', { name: '처음으로 되돌리기' }))
    const dialog = await screen.findByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: '되돌리기' }))

    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('넣기'))
    await waitFor(() =>
      expect(processRegion()).toHaveTextContent('새 글을 넣으면 처리 과정이 여기에 쌓입니다.'),
    )
  })

  it.each([
    ['끊김', 'DISCONNECT_BEFORE_APPLY'],
    ['실패', 'RUN_FAILED'],
  ] as const)('%s 상태에서 처음으로 되돌리기 뒤에도 처리 과정 영역을 비운다', async (_name, runFault) => {
    open({ runFault })
    await screen.findByRole('article', { name: RELEASED_UPDATE })
    fireEvent.click(pendingButton(Q021_TEXT))
    await within(processRegion()).findByRole('alert')

    fireEvent.click(screen.getByRole('button', { name: '처음으로 되돌리기' }))
    const dialog = await screen.findByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: '되돌리기' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    await waitFor(() =>
      expect(processRegion()).toHaveTextContent('새 글을 넣으면 처리 과정이 여기에 쌓입니다.'),
    )
    expect(within(processRegion()).queryByRole('alert')).toBeNull()
    expect(within(processRegion()).queryByRole('button', { name: '다시 재생' })).toBeNull()
  })
})
