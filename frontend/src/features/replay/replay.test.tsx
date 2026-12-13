import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ApiClient } from '@/api/client'
import { PACKAGE_ID, POSTS } from '@/api/mock/fixtures'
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
const pendingRegion = () => screen.getByRole('region', { name: '수집한 글' })
const menu = () => within(screen.getByRole('navigation', { name: '메뉴' }))
const menuLink = (name: string) => menu().getByRole('link', { name: new RegExp(`^${name}`) })

/** 메뉴로 화면을 옮긴다 */
function goTo(name: '이슈' | '준비 카드' | '수집함') {
  fireEvent.click(menuLink(name))
}

/** 수집함 화면의 넣을 글 목록이 그려질 때까지 기다린다 */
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

/** 수집함 화면으로 돌아온다 */
async function backToReplay() {
  goTo('수집함')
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

describe('수집함 재생 (SC-2 ①⑤)', () => {
  it('넣기 → 다섯 단계가 순서대로 쌓이고, 끝나면 문의 3건·다시 보기·결과 요약', async () => {
    open({}, `/apps/${PACKAGE_ID}`)
    expect(within(await issueCard()).getByText('문의 2건')).toBeInTheDocument()
    await backToReplay()

    fireEvent.click(pendingButton(Q021_TEXT))

    // 넣기를 눌러도 화면은 그대로이고, 같은 화면의 오른쪽 칸에 처리 과정이 보인다
    expect(screen.getByRole('heading', { level: 1, name: '수집함' })).toBeInTheDocument()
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
    // 수집함 화면에 있는 동안에는 메뉴에 "처리 중"을 덧붙이지 않는다
    expect(menuLink('수집함')).not.toHaveTextContent('처리 중')

    // 다른 화면으로 옮겨도 재생은 이어지고, 등록 버튼은 잠기며 메뉴에 "처리 중"이 보인다
    goTo('준비 카드')
    const planned = await screen.findByRole('article', { name: PLANNED_UPDATE })
    expect(within(planned).getByRole('button', { name: /^릴리스 노트 등록/ })).toBeDisabled()
    expect(menuLink('수집함')).toHaveTextContent('처리 중')

    await waitFor(() =>
      expect(within(planned).getByRole('button', { name: /^릴리스 노트 등록/ })).toBeEnabled(),
    )
    expect(menuLink('수집함')).not.toHaveTextContent('처리 중')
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
    expect(screen.getByRole('heading', { level: 1, name: '수집함' })).toBeInTheDocument()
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

  /** 준비 카드 목록에서 등록을 누른다. 화면을 옮기지 않고 목록 아래에 처리 과정이 보인다 */
  async function clickRegister() {
    const planned = await screen.findByRole('article', { name: PLANNED_UPDATE })
    fireEvent.click(within(planned).getByRole('button', { name: /^릴리스 노트 등록/ }))
    expect(screen.getByRole('heading', { level: 1, name: '준비 카드' })).toBeInTheDocument()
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
    // 등록 중에는 준비 카드 목록 화면에서 처리 과정이 보인다
    expect(await within(processRegion()).findByText(RUN_LABEL_TEXT)).toBeInTheDocument()

    // 끝나면 그 준비 카드로 옮겨진다
    await waitFor(() => expect(onPrepCard()).toBe(true))

    // 수집함 화면으로 돌아오면 끝난 처리 과정이 그대로 있다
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
    // 잘 끝난 등록의 처리 과정은 목록에 다시 보이지 않는다
    expect(screen.queryByRole('region', { name: '처리 과정' })).toBeNull()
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

    // 되돌리기는 처음 화면(이슈 목록)으로 보낸다. 수집함 화면으로 돌아와 확인한다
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

describe('모두 넣기 (수집함)', () => {
  const BATCH_TIMEOUT = { timeout: 15_000 }
  const PENDING_IDS = POSTS.filter((post) => post.seedRole === 'PENDING').map((post) => post.id)
  const FINISHED = '모두 넣었습니다. 결과가 이슈와 보류함에 반영됐습니다.'
  const STOPPED = '멈췄습니다. 남은 글은 넣지 않았습니다.'
  const LOCKED_NOTE = '처리 중인 일이 끝날 때까지 넣기 버튼을 잠급니다.'

  const playAllButton = () => within(pendingRegion()).getByRole('button', { name: '모두 넣기' })
  const batchStatus = () => within(processRegion()).getByRole('status')
  const batchList = () => within(processRegion()).getByRole('list', { name: '모두 넣기 진행' })
  /** 진행 목록의 글 한 줄(바로 아래 행만. 접힌 단계 목록의 행은 빼고) */
  function batchRow(text: RegExp): HTMLElement {
    const row = [...batchList().children].find((li) => text.test(li.textContent ?? ''))
    if (!row) throw new Error(`진행 줄을 찾지 못했습니다: ${text}`)
    return row as HTMLElement
  }
  const previewOf = (postId: string) => {
    const post = POSTS.find((p) => p.id === postId)
    if (!post) throw new Error(postId)
    return new RegExp(post.body.slice(0, 15).replace(/[.*+?^${}()|[\]\\]/g, '\\$&'))
  }

  /** 넣기 요청 순서와, 동시에 열린 재생 스트림의 최대 수를 센다 */
  function tracking(extra: (api: ApiClient) => ApiClient = (api) => api) {
    const plays: string[] = []
    let open = 0
    let maxOpen = 0
    const wrap = (base: ApiClient): ApiClient => {
      const api = extra(base)
      return {
        ...api,
        playPendingPost: (postId) => {
          plays.push(postId)
          return api.playPendingPost(postId)
        },
        subscribeRun: (runId, handlers) => {
          open += 1
          maxOpen = Math.max(maxOpen, open)
          let closed = false
          const close = () => {
            if (!closed) open -= 1
            closed = true
          }
          const stop = api.subscribeRun(runId, {
            ...handlers,
            onCompleted: (event) => {
              close()
              handlers.onCompleted(event)
            },
            onFailed: (event) => {
              close()
              handlers.onFailed(event)
            },
            onDisconnected: () => {
              close()
              handlers.onDisconnected()
            },
          })
          return () => {
            close()
            stop()
          }
        },
      }
    }
    return { wrap, plays, maxOpen: () => maxOpen, openNow: () => open }
  }

  it('아직 넣지 않은 글을 목록 순서대로 하나씩 넣고, 글마다 결과 줄과 링크가 남고, 이슈·보류함에 반영된다', async () => {
    const track = tracking()
    open({ wrap: track.wrap })
    await waitPending()
    await waitFor(() => expect(menuLink('보류함')).toHaveTextContent('리뷰 6 · 문의 2'))
    expect(playAllButton()).toBeEnabled()

    fireEvent.click(playAllButton())
    await waitFor(() => expect(batchStatus()).toHaveTextContent(FINISHED), BATCH_TIMEOUT)

    // 서버 순서 그대로, 한 번에 하나씩
    expect(track.plays).toEqual(PENDING_IDS)
    expect(track.maxOpen()).toBe(1)
    expect(batchList().children).toHaveLength(PENDING_IDS.length)

    // 붙은 글: 이슈 제목이 든 링크
    const q021 = within(batchRow(Q021_TEXT))
    expect(q021.getByRole('link', { name: "이슈 '타이틀 복귀 오류'에 붙음 (글 Q-021)" })).toHaveAttribute(
      'href',
      `/apps/${PACKAGE_ID}/issues/ISS-001`,
    )
    // 끝난 글의 다섯 단계는 접어 둔다
    expect(q021.getByText('단계 자세히 보기')).toBeInTheDocument()
    // 행마다 같은 글자라 접기 이름에 글 ID가 붙는다
    expect(q021.getByText('단계 자세히 보기').closest('summary')).toHaveAttribute(
      'aria-label',
      '단계 자세히 보기 (글 Q-021)',
    )
    const steps = q021.getByRole('list', { name: '처리 단계 (글 Q-021)' })
    expect(within(steps).getAllByRole('listitem')).toHaveLength(5)
    expect(steps.closest('details')).not.toHaveAttribute('open')

    // 보류로 간 글: 보류함 링크와 보류 이유
    const hold = within(batchRow(previewOf('Q-032')))
    expect(hold.getByRole('link', { name: '보류함으로 감 (글 Q-032)' })).toHaveAttribute(
      'href',
      `/apps/${PACKAGE_ID}/holds`,
    )
    expect(hold.getByText(/증상 불명/)).toBeInTheDocument()
    // 증상 불명은 1단계에서 끝나 남은 단계는 건너뜀
    const holdSteps = within(hold.getByRole('list', { name: '처리 단계 (글 Q-032)' })).getAllByRole('listitem')
    expect(holdSteps.filter((li) => li.textContent?.includes('건너뜀'))).toHaveLength(4)

    // 묶지 않은 글: 링크 없이 한 줄
    const ungrouped = within(batchRow(previewOf('Q-031')))
    expect(ungrouped.getByText('이슈에 묶지 않음')).toBeInTheDocument()
    expect(ungrouped.queryByRole('link')).toBeNull()

    // 왼쪽 목록: 모두 "넣음"과 "다시 보기", 모두 넣기는 넣을 글이 없어 잠기고 이유가 보인다
    await waitFor(() =>
      within(pendingRegion())
        .getAllByRole('listitem')
        .forEach((li) => expect(within(li).getByRole('button')).toHaveTextContent('다시 보기')),
    )
    expect(within(pendingRegion()).getAllByText('넣음')).toHaveLength(PENDING_IDS.length)
    expect(playAllButton()).toBeDisabled()
    expect(within(pendingRegion()).getByText('아직 넣지 않은 글이 없습니다.')).toBeInTheDocument()

    // 다른 화면에 바로 반영: 보류함 메뉴 건수(서버 값)와 이슈 목록의 문의 건수
    await waitFor(() => expect(menuLink('보류함')).toHaveTextContent('리뷰 6 · 문의 6'))
    await waitFor(async () => expect(within(await issueCard()).getByText('문의 3건')).toBeInTheDocument())

    // 보류함 화면에 넣은 글이 있다
    fireEvent.click(menuLink('보류함'))
    expect(await screen.findByRole('button', { name: '글 Q-036 옮기기' })).toBeInTheDocument()
  }, 30_000)

  it('이미 넣은 글은 건너뛴다', async () => {
    const track = tracking()
    open({ wrap: track.wrap })
    await waitPending()
    fireEvent.click(pendingButton(Q021_TEXT))
    await waitResult()
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기'))

    fireEvent.click(playAllButton())
    await waitFor(() => expect(batchStatus()).toHaveTextContent(FINISHED), BATCH_TIMEOUT)
    expect(track.plays).toEqual(PENDING_IDS)
    expect(batchList().children).toHaveLength(PENDING_IDS.length - 1)
    expect(within(batchList()).queryByText(Q021_TEXT)).toBeNull()
  }, 30_000)

  it('진행 중에는 넣기·다시 보기·모두 넣기·릴리스 노트 등록이 잠기고 이유가 보이며, 다른 화면에서도 이어진다', async () => {
    const gate = createRunGate()
    const track = tracking(gate.wrap)
    open({ wrap: track.wrap })
    await waitPending()
    gate.hold()
    fireEvent.click(playAllButton())
    fireEvent.click(playAllButton())

    await waitFor(() => expect(batchStatus()).toHaveTextContent('지금 처리 중인 글은 Q-021입니다.'))
    within(pendingRegion())
      .getAllByRole('listitem')
      .forEach((li) => expect(within(li).getByRole('button')).toBeDisabled())
    expect(playAllButton()).toBeDisabled()
    expect(within(pendingRegion()).getByText(LOCKED_NOTE)).toBeInTheDocument()
    // 지금 처리 중인 줄과 기다리는 줄
    expect(within(batchRow(Q022_TEXT)).getByText('대기')).toBeInTheDocument()
    await waitFor(() => expect(gate.pending()).toBeGreaterThanOrEqual(2))
    gate.release(2)
    expect(within(batchRow(Q021_TEXT)).getByText('처리 중 · 후보 검색')).toBeInTheDocument()

    goTo('준비 카드')
    const planned = await screen.findByRole('article', { name: PLANNED_UPDATE })
    expect(within(planned).getByRole('button', { name: /^릴리스 노트 등록/ })).toBeDisabled()
    expect(menuLink('수집함')).toHaveTextContent('처리 중')

    gate.releaseAll()
    await waitFor(() => expect(menuLink('수집함')).not.toHaveTextContent('처리 중'), BATCH_TIMEOUT)
    await waitFor(() => expect(within(planned).getByRole('button', { name: /^릴리스 노트 등록/ })).toBeEnabled())
    // 두 번 눌러도 처음 글은 한 번만 넣었다
    expect(track.plays.filter((id) => id === 'Q-021')).toHaveLength(1)
    await backToReplay()
    expect(batchStatus()).toHaveTextContent(FINISHED)
  }, 30_000)

  it('멈추기: 지금 글까지만 넣고 남은 글은 넣지 않는다', async () => {
    const gate = createRunGate()
    const track = tracking(gate.wrap)
    open({ wrap: track.wrap })
    await waitPending()
    gate.hold()
    fireEvent.click(playAllButton())
    await waitFor(() => expect(gate.pending()).toBeGreaterThanOrEqual(2))

    fireEvent.click(within(processRegion()).getByRole('button', { name: '멈추기' }))
    expect(batchStatus()).toHaveTextContent('지금 글까지만 넣고 멈춥니다.')
    expect(within(processRegion()).getByRole('button', { name: '멈추는 중…' })).toBeDisabled()

    gate.releaseAll()
    await waitFor(() => expect(batchStatus()).toHaveTextContent(STOPPED), BATCH_TIMEOUT)
    expect(track.plays).toEqual(['Q-021'])
    expect(within(batchRow(Q021_TEXT)).getByRole('link', { name: /타이틀 복귀 오류/ })).toBeInTheDocument()
    expect(within(batchRow(Q022_TEXT)).getByText('대기')).toBeInTheDocument()
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('다시 보기'))
    expect(pendingButton(Q022_TEXT)).toHaveTextContent('넣기')
    expect(pendingButton(Q022_TEXT)).toBeEnabled()
    expect(playAllButton()).toBeEnabled()
  }, 30_000)

  it('중간 글의 넣기 요청이 실패하면 그 글에 실패를 표시하고 멈춘다(남은 글은 대기)', async () => {
    const track = tracking((api) => ({
      ...api,
      playPendingPost: (postId) => api.playPendingPost(postId === 'Q-022' ? `${postId}-없음` : postId),
    }))
    open({ wrap: track.wrap })
    await waitPending()
    fireEvent.click(playAllButton())

    await waitFor(() => expect(batchStatus()).toHaveTextContent('글 Q-022에서 실패해 멈췄습니다.'), BATCH_TIMEOUT)
    expect(track.plays).toEqual(['Q-021', 'Q-022'])
    expect(within(batchRow(Q021_TEXT)).getByRole('link', { name: /타이틀 복귀 오류/ })).toBeInTheDocument()
    expect(within(batchRow(Q022_TEXT)).getByText('넣지 못함')).toBeInTheDocument()
    expect(within(batchRow(previewOf('Q-030'))).getByText('대기')).toBeInTheDocument()
    // 잠금이 풀려 다시 누를 수 있다
    expect(playAllButton()).toBeEnabled()
    expect(pendingButton(Q022_TEXT)).toHaveTextContent('넣기')
  }, 30_000)

  it('연결이 끊기면(반영 전) 그 글에 실패를 표시하고 멈춘다', async () => {
    const track = tracking()
    open({ wrap: track.wrap, runFault: 'DISCONNECT_BEFORE_APPLY' })
    await waitPending()
    fireEvent.click(playAllButton())
    await waitFor(() => expect(batchStatus()).toHaveTextContent('글 Q-021에서 실패해 멈췄습니다.'), BATCH_TIMEOUT)
    expect(within(batchRow(Q021_TEXT)).getByText('넣지 못함')).toHaveTextContent(DISCONNECTED)
    expect(within(batchRow(Q022_TEXT)).getByText('대기')).toBeInTheDocument()
    expect(track.plays).toEqual(['Q-021'])
    expect(pendingButton(Q021_TEXT)).toHaveTextContent('넣기')
  }, 30_000)

  it('처음으로 되돌리기를 하면 진행 중인 모두 넣기를 멈추고 비운다', async () => {
    const gate = createRunGate()
    const track = tracking(gate.wrap)
    open({ wrap: track.wrap })
    await waitPending()
    gate.hold()
    fireEvent.click(playAllButton())
    await waitFor(() => expect(gate.pending()).toBeGreaterThanOrEqual(2))

    fireEvent.click(screen.getByRole('button', { name: '처음으로 되돌리기' }))
    const dialog = await screen.findByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: '되돌리기' }))
    expect(await screen.findByRole('heading', { level: 1, name: '이슈' })).toBeInTheDocument()
    gate.releaseAll()
    expect(menuLink('수집함')).not.toHaveTextContent('처리 중')

    await backToReplay()
    await waitFor(() =>
      expect(processRegion()).toHaveTextContent('새 글을 넣으면 처리 과정이 여기에 쌓입니다.'),
    )
    expect(within(processRegion()).queryByRole('list', { name: '모두 넣기 진행' })).toBeNull()
    expect(batchStatus().textContent).toBe('')
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('넣기'))
    expect(playAllButton()).toBeEnabled()
    expect(track.plays).toEqual(['Q-021'])
  }, 30_000)

  it('처음으로 되돌리기는 요청을 보내기 전에 모두 넣기를 멈춘다(되돌리는 동안 끝난 글이 다시 반영되지 않게)', async () => {
    let releaseReset: (() => void) | undefined
    const track = tracking((api) => ({
      ...api,
      resetVisitor: () =>
        new Promise<void>((resolve, reject) => {
          releaseReset = () => void api.resetVisitor().then(resolve, reject)
        }),
    }))
    open({ stepGapMs: 50, wrap: track.wrap })
    await waitPending()
    fireEvent.click(playAllButton())
    await waitFor(() => expect(track.openNow()).toBe(1))

    fireEvent.click(screen.getByRole('button', { name: '처음으로 되돌리기' }))
    const dialog = await screen.findByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: '되돌리기' }))
    // 되돌리기 응답이 오기 전에 이미 듣던 재생을 닫고 모두 넣기를 멈췄다
    await waitFor(() => expect(releaseReset).toBeDefined())
    expect(track.openNow()).toBe(0)
    expect(menuLink('수집함')).not.toHaveTextContent('처리 중')

    act(() => releaseReset?.())
    expect(await screen.findByRole('heading', { level: 1, name: '이슈' })).toBeInTheDocument()
    await backToReplay()
    await waitFor(() => expect(pendingButton(Q021_TEXT)).toHaveTextContent('넣기'))
    expect(track.plays).toEqual(['Q-021'])
  }, 30_000)

  it('진행 알림 영역은 비어 있어도 숨기지 않고, 넣은 글은 흐리게(불투명도) 하지 않는다', async () => {
    open()
    await waitPending()
    // 화면 낭독기가 첫 알림을 놓치지 않도록 늘 있는 영역(display:none 되는 클래스 없음)
    expect(batchStatus().textContent).toBe('')
    expect(batchStatus().className).not.toMatch(/(^|\s)(empty:)?hidden(\s|$)/)

    fireEvent.click(playAllButton())
    await waitFor(() => expect(batchStatus()).toHaveTextContent(FINISHED), BATCH_TIMEOUT)
    const row = pendingRow(Q021_TEXT)
    expect(within(row).getByText('넣음')).toBeInTheDocument()
    // 글자 대비 4.5 이상을 지키기 위해 불투명도로 흐리게 하지 않는다
    expect(within(row).getByText('넣음').closest('[class*="opacity-"]')).toBeNull()
    expect(within(row).getByText(Q021_TEXT).closest('[class*="opacity-"]')).toBeNull()
  }, 30_000)
})
