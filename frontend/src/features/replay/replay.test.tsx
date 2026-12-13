import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ApiClient } from '@/api/client'
import { PACKAGE_ID } from '@/api/mock/fixtures'
import { createMockApi, type MockRunFault } from '@/api/mock/mockApi'
import { createMemoryStorage, createRunGate, renderApp } from '@/test/renderApp'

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

function open(
  { stepGapMs = 0, runFault = null, wrap = (api) => api }: OpenOptions = {},
  path = `/apps/${PACKAGE_ID}/replay`,
) {
  const storage = createMemoryStorage()
  const result = renderApp(
    path,
    () => wrap(createMockApi({ latencyMs: 0, stepGapMs, storage, runFault })),
    { storage },
  )
  restore = result.restore
  return result
}

const processRegion = () => screen.getByRole('region', { name: '처리 과정' })
const pendingRegion = () => screen.getByRole('region', { name: '새 글 넣기' })
const menu = () => within(screen.getByRole('navigation', { name: '메뉴' }))
const menuLink = (name: string) => menu().getByRole('link', { name: new RegExp(`^${name}`) })

/** 메뉴로 화면을 옮긴다 */
function goTo(name: '이슈' | '준비 카드' | '새 글 넣기') {
  fireEvent.click(menuLink(name))
}

/** 새 글 넣기 화면의 넣을 글 목록이 그려질 때까지 기다린다 */
async function waitPending() {
  await waitFor(() => expect(within(pendingRegion()).getAllByRole('listitem').length).toBeGreaterThan(0))
}

function pendingRow(text: RegExp): HTMLElement {
  const row = within(pendingRegion())
    .getAllByRole('listitem')
    .find((li) => text.test(li.textContent ?? ''))
  if (!row) throw new Error('재생 대기 글을 찾지 못했습니다')
  return row
}

const pendingButton = (text: RegExp) => within(pendingRow(text)).getByRole('button')

/** 이슈 목록 화면으로 옮겨 타이틀 복귀 오류 행을 찾는다 */
async function issueCard() {
  if (!screen.queryByRole('heading', { level: 1, name: '이슈' })) goTo('이슈')
  const update = await screen.findByRole('article', { name: RELEASED_UPDATE })
  return within(update).getByRole('link', { name: /타이틀 복귀 오류/ })
}

/** 새 글 넣기 화면으로 돌아온다 */
async function backToReplay() {
  goTo('새 글 넣기')
  await waitPending()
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
    open({}, `/apps/${PACKAGE_ID}`)
    expect(within(await issueCard()).getByText('문의 2건')).toBeInTheDocument()
    await backToReplay()

    fireEvent.click(pendingButton(Q021_TEXT))

    // 넣기를 눌러도 화면은 그대로이고, 같은 화면의 오른쪽 칸에 처리 과정이 보인다
    expect(screen.getByRole('heading', { level: 1, name: '새 글 넣기' })).toBeInTheDocument()
    expect(await within(processRegion()).findByRole('list', { name: '처리 단계' })).toBeInTheDocument()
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

    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기'))
    expect(within(processRegion()).queryByText('재생 중…')).toBeNull()
    await waitFor(async () => expect(within(await issueCard()).getByText('문의 3건')).toBeInTheDocument())
    const countLines = within(await issueCard()).getAllByRole('listitem')
    expect(countLines[0]).toHaveTextContent('JP 전 0/23 → 후 10/28 · 증가')
    // 다른 화면에 다녀와도 처리 과정은 그대로 남는다
    await backToReplay()
    expect(within(processRegion()).getByRole('group', { name: '재생 결과' })).toBeInTheDocument()
  })

  it('다시 보기 → 단계가 다시 쌓이고 "이미 반영된 재생", 문의는 여전히 3건', async () => {
    open()
    await waitPending()
    fireEvent.click(pendingButton(Q021_TEXT))
    await waitResult()
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기'))

    fireEvent.click(pendingButton(Q021_TEXT))
    // 처음부터 다시 시작한다(이전 단계 목록을 비운다)
    expect(within(processRegion()).queryByRole('group', { name: '재생 결과' })).toBeNull()

    const result = await waitResult()
    expect(stepLines()).toHaveLength(5)
    expect(result.getByText('이미 반영된 재생입니다. 건수는 바뀌지 않았습니다.')).toBeInTheDocument()
    await waitFor(async () => expect(within(await issueCard()).getByText('문의 3건')).toBeInTheDocument())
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
    await waitPending()
    const button = pendingButton(Q021_TEXT)
    fireEvent.click(button)
    fireEvent.click(button)

    expect(button).toBeDisabled()
    expect(pendingButton(Q022_TEXT)).toBeDisabled()
    expect(await within(processRegion()).findByText('재생 중…')).toBeInTheDocument()
    // 새 글 넣기 화면에 있는 동안에는 메뉴에 "처리 중"을 덧붙이지 않는다
    expect(menuLink('새 글 넣기')).not.toHaveTextContent('처리 중')

    // 다른 화면으로 옮겨도 재생은 이어지고, 등록 버튼은 잠기며 메뉴에 "처리 중"이 보인다
    goTo('준비 카드')
    const planned = await screen.findByRole('article', { name: PLANNED_UPDATE })
    expect(within(planned).getByRole('button', { name: /^릴리스 노트 등록/ })).toBeDisabled()
    expect(menuLink('새 글 넣기')).toHaveTextContent('처리 중')

    await waitFor(() =>
      expect(within(planned).getByRole('button', { name: /^릴리스 노트 등록/ })).toBeEnabled(),
    )
    expect(menuLink('새 글 넣기')).not.toHaveTextContent('처리 중')
    expect(playCalls).toBe(1)
    await backToReplay()
    await waitResult()
    expect(pendingButton(Q022_TEXT)).toBeEnabled()
  })

  it('반영 전에 끊기면 끊김 문구, 문의 2건 그대로, "다시 재생"으로 성공', async () => {
    open({ runFault: 'DISCONNECT_BEFORE_APPLY' })
    await waitPending()
    fireEvent.click(pendingButton(Q021_TEXT))

    const alert = await within(processRegion()).findByRole('alert')
    expect(alert).toHaveTextContent(DISCONNECTED)
    expect(stepLines()).toHaveLength(2)
    expect(pendingButton(Q021_TEXT)).toHaveTextContent('넣기')

    fireEvent.click(within(alert).getByRole('button', { name: '다시 재생' }))
    await waitResult()
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기'))
    await waitFor(async () => expect(within(await issueCard()).getByText('문의 3건')).toBeInTheDocument())
  })

  it('반영 뒤 끊기면 반영된 것으로 처리한다(문의 3건, 다시 보기)', async () => {
    open({ runFault: 'DISCONNECT_AFTER_APPLY' })
    await waitPending()
    fireEvent.click(pendingButton(Q021_TEXT))

    const result = await waitResult()
    expect(result.getByText('연결이 끊겼지만 결과는 반영됐습니다.')).toBeInTheDocument()
    expect(within(processRegion()).queryByRole('alert')).toBeNull()
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기'))
    await waitFor(async () => expect(within(await issueCard()).getByText('문의 3건')).toBeInTheDocument())
  })

  it('run.failed면 서버 message를 보여 준다', async () => {
    open({ runFault: 'RUN_FAILED' })
    await waitPending()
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
    await waitPending()
    fireEvent.click(pendingButton(Q021_TEXT))
    const alert = await within(processRegion()).findByRole('alert')
    expect(within(alert).getByRole('button', { name: '다시 재생' })).toBeInTheDocument()
    expect(pendingButton(Q022_TEXT)).toBeEnabled()
  })
})

describe('run.completed의 post가 null일 때', () => {
  it('화면이 비지 않고 "반영되지 않았습니다" 안내를 보여 준다', async () => {
    open({
      wrap: (api) => ({
        ...api,
        subscribeRun: (runId, handlers) =>
          api.subscribeRun(runId, {
            ...handlers,
            onCompleted: (event) =>
              handlers.onCompleted(
                'post' in event ? { ...event, applied: false, post: null } : event,
              ),
          }),
      }),
    })
    await waitPending()
    fireEvent.click(pendingButton(Q021_TEXT))

    const result = await waitResult()
    expect(
      result.getByText('이미 반영되었거나 되돌리기로 반영되지 않았습니다.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1, name: '새 글 넣기' })).toBeInTheDocument()
  })
})

describe('지금 단계 표시', () => {
  it('아직 안 온 단계 중 첫 번째만 지금 단계로 표시된다', async () => {
    open({ stepGapMs: 60 })
    await waitPending()
    fireEvent.click(pendingButton(Q021_TEXT))
    const current = await waitFor(() => {
      const found = within(processRegion())
        .getAllByRole('listitem')
        .filter((li) => li.getAttribute('aria-current') === 'step')
      expect(found).toHaveLength(1)
      return found[0]
    })
    expect(current.textContent).toMatch(/^\d+\. /)
    await waitResult()
    expect(
      within(processRegion())
        .getAllByRole('listitem')
        .some((li) => li.getAttribute('aria-current') === 'step'),
    ).toBe(false)
  })
})

describe('릴리스 노트 등록 재생', () => {
  const PREP_CARDS = `/apps/${PACKAGE_ID}/prep-cards`

  /** 준비 카드 목록에서 등록을 누른다. 처리 과정이 보이도록 새 글 넣기 화면으로 옮겨진다 */
  async function clickRegister() {
    const planned = await screen.findByRole('article', { name: PLANNED_UPDATE })
    fireEvent.click(within(planned).getByRole('button', { name: /^릴리스 노트 등록/ }))
    await screen.findByRole('heading', { level: 1, name: '새 글 넣기' })
  }

  const onPrepCard = () => screen.queryByRole('region', { name: '준비 카드' }) !== null

  /** 준비 카드 목록으로 옮겨 예정 업데이트 행을 찾는다 */
  async function plannedRow() {
    goTo('준비 카드')
    return screen.findByRole('article', { name: PLANNED_UPDATE })
  }

  it('네 단계 → 준비 카드 경로로 이동하고 버튼이 "준비 카드" 링크로 바뀐다', async () => {
    open({ stepGapMs: 10 }, PREP_CARDS)
    await clickRegister()
    // 등록 중에는 새 글 넣기 화면에서 처리 과정이 보인다
    expect(await within(processRegion()).findByText(RUN_LABEL_TEXT)).toBeInTheDocument()

    // 끝나면 그 준비 카드로 옮겨진다
    await waitFor(() => expect(onPrepCard()).toBe(true))

    // 새 글 넣기 화면으로 돌아오면 끝난 처리 과정이 그대로 있다
    await backToReplay()
    const prepResult = await waitResult()
    expect(prepResult.getByRole('link', { name: '준비 카드 보기' })).toHaveAttribute('href', `/apps/${PACKAGE_ID}/updates/UPD-livly-3.3.0/prep-card`)
    const lines = stepLines()
    expect(lines).toHaveLength(4)
    lines.forEach((line, index) => {
      expect(line.startsWith(`${index + 1}. ${PREP_STEP_NAMES[index]} — `)).toBe(true)
    })
    const planned = await plannedRow()
    await waitFor(() =>
      expect(within(planned).getByRole('link', { name: /^준비 카드/ })).toHaveAttribute(
        'href',
        `/apps/${PACKAGE_ID}/updates/UPD-livly-3.3.0/prep-card`,
      ),
    )
    expect(within(planned).queryByRole('button', { name: /^릴리스 노트 등록/ })).toBeNull()
  })

  it('등록 중에 다른 화면으로 가면 끝나도 준비 카드로 옮기지 않는다', async () => {
    const gate = createRunGate()
    const visited: string[] = []
    const storage = createMemoryStorage()
    const result = renderApp(
      PREP_CARDS,
      (api) => gate.wrap(api),
      { storage, mockOptions: { stepGapMs: 0 }, onLocation: (pathname) => visited.push(pathname) },
    )
    restore = result.restore
    gate.hold()
    await clickRegister()
    await waitFor(() => expect(gate.pending()).toBeGreaterThanOrEqual(6))

    // 재생이 끝나기 전에 이슈 화면으로 옮긴다
    goTo('이슈')
    await screen.findByRole('heading', { level: 1, name: '이슈' })
    gate.releaseAll()

    // 끝난 뒤에도 이슈 화면 그대로이고, 준비 카드 목록의 버튼은 링크로 바뀐다(데이터는 새로 불러옴)
    const planned = await plannedRow()
    await waitFor(() => expect(within(planned).getByRole('link', { name: /^준비 카드/ })).toBeInTheDocument())
    expect(visited.some((pathname) => pathname.endsWith('/prep-card'))).toBe(false)
    await backToReplay()
    expect((await waitResult()).getByRole('link', { name: '준비 카드 보기' })).toBeInTheDocument()
  })

  it('반영 전에 끊기면 끊김 문구, 등록 버튼 그대로', async () => {
    open({ runFault: 'DISCONNECT_BEFORE_APPLY' }, PREP_CARDS)
    await clickRegister()
    const alert = await within(processRegion()).findByRole('alert')
    expect(alert).toHaveTextContent(DISCONNECTED)
    expect(onPrepCard()).toBe(false)
    const planned = await plannedRow()
    expect(within(planned).getByRole('button', { name: /^릴리스 노트 등록/ })).toBeEnabled()
  })

  it('반영 뒤 끊기면 등록된 것으로 보고 준비 카드로 이동', async () => {
    open({ runFault: 'DISCONNECT_AFTER_APPLY', stepGapMs: 10 }, PREP_CARDS)
    await clickRegister()
    await waitFor(() => expect(onPrepCard()).toBe(true))
    await backToReplay()
    const result = await waitResult()
    expect(result.getByText('연결이 끊겼지만 결과는 반영됐습니다.')).toBeInTheDocument()
    const planned = await plannedRow()
    await waitFor(() => expect(within(planned).getByRole('link', { name: /^준비 카드/ })).toBeInTheDocument())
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
    await waitPending()
    fireEvent.click(pendingButton(Q021_TEXT))
    await within(processRegion()).findByText(RUN_LABEL_TEXT)
    unmount()
    expect(stopped).toBe(1)
    await act(() => new Promise((resolve) => setTimeout(resolve, 250)))
    expect(errors).not.toHaveBeenCalled()
  })

  it('처음으로 되돌리기 뒤에는 처리 과정 영역을 비운다', async () => {
    open()
    await waitPending()
    fireEvent.click(pendingButton(Q021_TEXT))
    await waitResult()
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기'))

    fireEvent.click(screen.getByRole('button', { name: '처음으로 되돌리기' }))
    const dialog = await screen.findByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: '되돌리기' }))

    // 되돌리기는 처음 화면(이슈 목록)으로 보낸다. 새 글 넣기 화면으로 돌아와 확인한다
    expect(await screen.findByRole('heading', { level: 1, name: '이슈' })).toBeInTheDocument()
    await backToReplay()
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
    await waitPending()
    fireEvent.click(pendingButton(Q021_TEXT))
    await within(processRegion()).findByRole('alert')

    fireEvent.click(screen.getByRole('button', { name: '처음으로 되돌리기' }))
    const dialog = await screen.findByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: '되돌리기' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(await screen.findByRole('heading', { level: 1, name: '이슈' })).toBeInTheDocument()
    await backToReplay()
    await waitFor(() =>
      expect(processRegion()).toHaveTextContent('새 글을 넣으면 처리 과정이 여기에 쌓입니다.'),
    )
    expect(within(processRegion()).queryByRole('alert')).toBeNull()
    expect(within(processRegion()).queryByRole('button', { name: '다시 재생' })).toBeNull()
  })
})
