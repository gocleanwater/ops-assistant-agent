// 데모용 가상 데이터입니다. 실제 ENSAPIA의 기록이나 규정이 아닙니다.
// 가짜 응답 계층(src/api/mock)의 고정 데이터. 숫자는 시연 조건(SC-1~SC-5)에 맞춰 정했다.
// 리뷰 본문은 실제 리뷰를 옮긴 것이 아니다. 실제 리뷰(review-analysis/)에서 증상의 종류, 말투, 길이만 참고해 새로 지은 문장이다.
// 계약(04-api 0.3)대로 REVIEW는 synthetic: false로 두고, 가짜 응답 모드라는 표시는 화면이 따로 띄운다.
// REVIEW 글에는 계정·결제·제재 같은 가상 기록을 붙이지 않고, 실명·유저 ID·연락처를 넣지 않는다.
// 매뉴얼 조항(CLAUSES)은 가짜 응답 모드 전용이다. 번호와 제목이 data/seed/manual/bug-report.md와 맞지 않으며
// (특히 M-08~M-12), 실제 RAG 연결 전에 매뉴얼 시드와 맞춰야 한다.
//
// 글을 더할 때: 분모(MARKET_WINDOWS.total)는 "그 기간에 수집된 모든 리뷰 수"라서, 같은 마켓·기간에 든
// fixture REVIEW 수가 total을 넘으면 안 된다. mockApi.test.ts의 "고정 데이터 불변식"이 이것을 검사한다.

import type {
  Channel,
  DraftKind,
  HoldReason,
  IssueAction,
  Lang,
  ManualClause,
  Market,
  Meta,
  PostResult,
  PostSummary,
  PrepCardItemEditable,
  QuestionEditable,
  RelatedChangeItem,
  StepCompleted,
  TicketEditable,
  TypeLabel,
  Urgency,
} from '../types'
import { addDays } from './dates'

/* ------------------------------------------------------------------ */
/* 기본 값                                                              */
/* ------------------------------------------------------------------ */

export const PACKAGE_ID = 'jp.cocone.livly'
export const DEMO_DATE = '2026-12-04'
/** 수집 범위의 끝(요구사항 2장). 후 기간이 이 날을 넘으면 비교 불가(수집 기간 부족) */
export const COLLECTION_END = '2026-12-03'
/**
 * 수집 범위의 시작(요구사항 2장). JP는 500건 상한에 닿아 가장 이른 리뷰의 다음 날,
 * KR은 닿지 않아 데모 기간의 첫날이다(요구사항 6장 리블리 데이터 설명)
 */
export const COLLECTION_START: Readonly<Record<Market, string>> = {
  JP: '2026-03-30',
  KR: '2025-12-04',
}
/** 처리 범위(기능명세서 7장 processedFrom / processedTo, D-27). 밖의 날이 하루라도 있으면 비교 불가(처리 범위 밖) */
export const PROCESSED_FROM = '2026-11-03'
export const PROCESSED_TO = '2026-11-30'
/** 전·후 기간의 길이(요구사항 2장, D-08) */
export const WINDOW_DAYS = 14
/** 그 앱의 마켓. 순서는 JP, KR (04-api 0.3) */
export const APP_MARKETS: readonly Market[] = ['JP', 'KR']
export const RUN_LABEL = '저장된 실행 재생(고정 데이터 기준)'
export const BASE_DATE_NOTE_ESTIMATED = '추정 출시일 기준 비교'

export const META: Meta = {
  demoDate: DEMO_DATE,
  banner:
    '앱 리뷰만 실제 데이터이고, 문의·업데이트 내용·업무 매뉴얼은 데모용 가상 데이터입니다. 실제 ENSAPIA의 기록이나 규정이 아닙니다.',
  windowDays: WINDOW_DAYS,
  apps: [
    {
      packageId: PACKAGE_ID,
      nameKo: '리블리 아일랜드',
      nameJa: 'リヴリーアイランド',
      processed: true,
    },
  ],
  rejectReasons: [
    { code: 'WRONG_ISSUE', label: '이슈가 다름' },
    { code: 'INSUFFICIENT_EVIDENCE', label: '근거 부족' },
    { code: 'WRONG_CONTENT', label: '내용이 틀림' },
    { code: 'NOT_NEEDED', label: '필요 없음' },
    { code: 'OTHER', label: '기타' },
  ],
}

/* ------------------------------------------------------------------ */
/* 업데이트와 (업데이트, 마켓) 표                                         */
/* ------------------------------------------------------------------ */

export interface FixtureUpdate {
  id: string
  packageId: string
  kind: string
  label: string
  /** 기준일. null이면 출시일 알 수 없음 */
  baseDate: string | null
  baseDateEstimated: boolean
  synthetic: boolean
}

export const UPDATES: readonly FixtureUpdate[] = [
  {
    id: 'UPD-livly-3.3.0',
    packageId: PACKAGE_ID,
    kind: 'VERSION',
    label: '3.3.0 (예정)',
    baseDate: '2026-12-10',
    baseDateEstimated: false,
    synthetic: true,
  },
  {
    id: 'UPD-livly-3.2.0',
    packageId: PACKAGE_ID,
    kind: 'VERSION',
    label: '3.2.0',
    baseDate: '2026-11-26',
    baseDateEstimated: true,
    synthetic: false,
  },
  {
    id: 'UPD-livly-3.1.1',
    packageId: PACKAGE_ID,
    kind: 'VERSION',
    label: '3.1.1',
    baseDate: '2026-11-23',
    baseDateEstimated: true,
    synthetic: false,
  },
  {
    id: 'UPD-livly-3.1.0',
    packageId: PACKAGE_ID,
    kind: 'VERSION',
    label: '3.1.0',
    baseDate: '2026-11-17',
    baseDateEstimated: true,
    synthetic: false,
  },
  {
    id: 'UPD-livly-3.0.0',
    packageId: PACKAGE_ID,
    kind: 'VERSION',
    label: '3.0.0',
    baseDate: '2026-11-04',
    baseDateEstimated: true,
    synthetic: false,
  },
]

export interface WindowPeriod {
  from: string
  to: string
  /** 분모: 그 앱·마켓·기간에 수집된 모든 REVIEW 수(C-5) */
  total: number
}

/**
 * (업데이트, 마켓)마다 고정된 기간과 분모. 분자는 방문자의 소속으로 매번 센다.
 * 비교 불가(C-6) 여부는 여기 적지 않고 수집 범위·처리 범위로 mockServer가 정한다
 */
export interface MarketWindow {
  updateId: string
  market: Market
  before: WindowPeriod
  after: WindowPeriod
}

function marketWindow(
  updateId: string,
  baseDate: string,
  market: Market,
  beforeTotal: number,
  afterTotal: number,
): MarketWindow {
  return {
    updateId,
    market,
    before: {
      from: addDays(baseDate, -WINDOW_DAYS),
      to: addDays(baseDate, -1),
      total: beforeTotal,
    },
    after: {
      from: baseDate,
      to: addDays(baseDate, WINDOW_DAYS - 1),
      total: afterTotal,
    },
  }
}

/**
 * 3.1.1과 3.2.0은 후 기간이 수집 끝(2026-12-03)을 넘어 비교 불가(수집 기간 부족)이고,
 * 3.0.0은 전 기간(10-21~11-03)이 처리 범위(11-03~11-30) 밖이라 비교 불가(처리 범위 밖)다
 */
export const MARKET_WINDOWS: readonly MarketWindow[] = [
  marketWindow('UPD-livly-3.2.0', '2026-11-26', 'JP', 25, 17),
  marketWindow('UPD-livly-3.2.0', '2026-11-26', 'KR', 3, 2),
  marketWindow('UPD-livly-3.1.1', '2026-11-23', 'JP', 26, 24),
  marketWindow('UPD-livly-3.1.1', '2026-11-23', 'KR', 2, 3),
  marketWindow('UPD-livly-3.1.0', '2026-11-17', 'JP', 23, 28),
  marketWindow('UPD-livly-3.1.0', '2026-11-17', 'KR', 4, 2),
  marketWindow('UPD-livly-3.0.0', '2026-11-04', 'JP', 20, 25),
  marketWindow('UPD-livly-3.0.0', '2026-11-04', 'KR', 3, 5),
]

/* ------------------------------------------------------------------ */
/* 매뉴얼 조항                                                           */
/* ------------------------------------------------------------------ */

export const CLAUSES: readonly ManualClause[] = [
  {
    id: 'bug-report#M-01',
    number: 'M-01',
    kind: 'REQUIRED_INFO',
    title: '기기 정보',
    body: '(가상 규정) 버그 제보에는 기기 모델명을 받는다. 없으면 제보자에게 한 번 묻는다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-02',
    number: 'M-02',
    kind: 'REQUIRED_INFO',
    title: 'OS 버전',
    body: '(가상 규정) 버그 제보에는 OS 버전을 받는다. 기기 정보와 함께 묻는다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-03',
    number: 'M-03',
    kind: 'REQUIRED_INFO',
    title: '앱 버전',
    body: '(가상 규정) 버그 제보에는 앱 버전을 받는다. 리뷰의 버전 칸이 있으면 따로 묻지 않는다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-04',
    number: 'M-04',
    kind: 'REQUIRED_INFO',
    title: '재현 절차',
    body: '(가상 규정) 버그 제보에는 문제가 생기기 직전의 조작 순서를 받는다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-05',
    number: 'M-05',
    kind: 'HANDOFF',
    title: '개발팀 전달 기준',
    body: '(가상 규정) 같은 증상의 제보가 5건 이상이면 재현 절차를 정리해 개발팀에 티켓으로 전달한다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-06',
    number: 'M-06',
    kind: 'PROCEDURE',
    title: '유료 구역 오류 대응',
    body: '(가상 규정) 유료 구역에 들어갈 수 없다는 제보는 긴급으로 보고, 결제 기록 확인을 개발팀에 요청한다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-07',
    number: 'M-07',
    kind: 'PROCEDURE',
    title: '이벤트 전 사전 점검',
    body: '(가상 규정) 유료 구역과 관련된 이벤트는 시작 전에 진입 경로를 개발팀과 함께 점검한다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-08',
    number: 'M-08',
    kind: 'PROCEDURE',
    title: '결제 미반영 대응',
    body: '(가상 규정) 결제했는데 재화가 들어오지 않았다는 제보는 긴급으로 본다. 문의로 들어온 건은 결제 날짜와 시각, 상품 이름, 결제 수단을 받아 결제 기록 확인을 개발팀에 요청한다. 리뷰로 들어온 건은 리뷰 답글에서 결제 정보를 묻지 않고 문의 창구로 안내한다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-09',
    number: 'M-09',
    kind: 'PROCEDURE',
    title: '강제 종료·멈춤 제보 정리',
    body: '(가상 규정) 앱이 꺼지거나 멈춘다는 제보는 멈추기 직전 화면, 그 화면에 머문 시간, 같은 조작에서 반복되는지를 기록하고 기기·OS별로 나눠 개발팀에 전달한다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-10',
    number: 'M-10',
    kind: 'PROCEDURE',
    title: '기기 한정 표시 문제',
    body: '(가상 규정) 특정 기기에서만 화면이 어긋나거나 잘린다는 제보는 기기 모델명, OS 버전, 화면 설정(내비게이션 방식, 글자 크기)을 받아 기종별 표로 정리해 전달한다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-11',
    number: 'M-11',
    kind: 'PROCEDURE',
    title: '임시 해결 방법 안내',
    body: '(가상 규정) 개발팀이 확인한 임시 해결 방법이 있으면 같은 이슈의 제보자 모두에게 같은 문장으로 안내하고, 안내한 날짜를 이슈 기록에 남긴다. 확인되지 않은 방법은 안내하지 않는다.',
    synthetic: true,
  },
  {
    id: 'bug-report#M-12',
    number: 'M-12',
    kind: 'HANDOFF',
    title: '긴급 낮음 이슈 묶음 전달',
    body: '(가상 규정) 게임 진행에 지장이 없는 긴급 낮음 이슈는 바로 티켓으로 보내지 않고, 매주 월요일에 묶어서 개발팀에 전달한다.',
    synthetic: true,
  },
]

/** 빠진 정보 키. REQUIRED_INFO 조항마다 하나(기능명세서 3.3) */
export type InfoKey = 'DEVICE' | 'OS_VERSION' | 'APP_VERSION' | 'REPRO_STEPS'

/** 조항 머리말의 "대상: REVIEW, INQUIRY"(기능명세서 6.4) */
const REQUIRED_INFO_TARGET_CHANNELS: readonly Channel[] = ['REVIEW', 'INQUIRY']

/**
 * 빠진 정보 키와 조항의 대응. 순서가 missingInfo의 순서다.
 * targetChannels에 글의 채널이 없으면 그 글은 대상 아님(기능명세서 3.3 ②, ERD manual_clause.target_channels)
 */
export const REQUIRED_INFO: readonly {
  infoKey: InfoKey
  clauseId: string
  targetChannels: readonly Channel[]
}[] = [
  { infoKey: 'DEVICE', clauseId: 'bug-report#M-01', targetChannels: REQUIRED_INFO_TARGET_CHANNELS },
  { infoKey: 'OS_VERSION', clauseId: 'bug-report#M-02', targetChannels: REQUIRED_INFO_TARGET_CHANNELS },
  { infoKey: 'APP_VERSION', clauseId: 'bug-report#M-03', targetChannels: REQUIRED_INFO_TARGET_CHANNELS },
  { infoKey: 'REPRO_STEPS', clauseId: 'bug-report#M-04', targetChannels: REQUIRED_INFO_TARGET_CHANNELS },
]

/* ------------------------------------------------------------------ */
/* 글                                                                   */
/* ------------------------------------------------------------------ */

/** 글별 확인 결과. CONFIRMED / MISSING, null은 확인 행 없음(미확인) */
export type InfoCheck = 'CONFIRMED' | 'MISSING' | null

export interface FixturePost {
  id: string
  packageId: string
  channel: Channel
  market: Market | null
  lang: Lang
  postedOn: string
  rating: number | null
  appVersion: string | null
  /** 본문. 응답에는 앞 200자만 excerpt로 나간다 */
  body: string
  synthetic: boolean
  /** INITIAL: 초기 글, PENDING: 재생 대기 글 */
  seedRole: 'INITIAL' | 'PENDING'
  /** 시드 처리 결과. 재생 대기 글은 재생했을 때의 결과다 */
  result: PostResult
  holdReason: HoldReason | null
  typeLabel: TypeLabel | null
  symptomKo: string | null
  stage: string | null
  reason: string | null
  urgency: Urgency | null
  urgencyReason: string | null
  issueId: string | null
  /** 시드 처리 때 만든 세 언어 요약. 없으면 null(요약을 만들지 않은 글) */
  summary: PostSummary | null
  /**
   * 글별 확인 행(post_info_check). 키가 없거나 null이면 확인 행 없음(미확인).
   * 대상인지는 여기서 정하지 않고 REQUIRED_INFO의 targetChannels로 정한다
   */
  infoChecks: Partial<Record<InfoKey, InfoCheck>>
}

type PostSeed = Pick<FixturePost, 'id' | 'postedOn' | 'body'> &
  Partial<FixturePost>

const POST_DEFAULTS = {
  packageId: PACKAGE_ID,
  seedRole: 'INITIAL',
  holdReason: null,
  symptomKo: null,
  stage: null,
  reason: null,
  urgencyReason: null,
  issueId: null,
  // 판단 묶음(ISS00n_JUDGMENT)이 없는 글은 요약 없이 둔다(요약이 없는 글도 화면이 견디는지 보려고)
  summary: null,
  infoChecks: {},
} as const

function review(seed: PostSeed): FixturePost {
  return {
    ...POST_DEFAULTS,
    channel: 'REVIEW',
    market: 'JP',
    lang: 'ja',
    rating: 1,
    appVersion: null,
    synthetic: false,
    result: 'UNPROCESSED',
    typeLabel: null,
    urgency: null,
    ...seed,
  }
}

function inquiry(seed: PostSeed): FixturePost {
  return {
    ...POST_DEFAULTS,
    channel: 'INQUIRY',
    lang: 'ko',
    result: 'UNPROCESSED',
    typeLabel: null,
    urgency: null,
    ...seed,
    market: null,
    rating: null,
    appVersion: null,
    synthetic: true,
  }
}

const ISS001_JUDGMENT = {
  result: 'ATTACHED',
  typeLabel: 'BUG',
  symptomKo: '유료 구역(GLL)에 들어가면 오류가 나고 타이틀 화면으로 돌아감',
  stage: '유료 구역(GLL) 진입',
  reason:
    '유료 구역에 들어갈 때 타이틀 화면으로 돌아간다는 증상과 발생 단계가 이 이슈의 글들과 같아 붙였습니다.',
  urgency: 'HIGH',
  urgencyReason: '돈을 내고 산 구역에 들어갈 수 없다는 내용입니다.',
  issueId: 'ISS-001',
  summary: {
    ko: '유료 구역(GLL)에 들어가려 하면 오류가 나고 타이틀 화면으로 돌아간다는 글입니다.',
    ja: '有料エリア(GLL)に入ろうとするとエラーになり、タイトル画面に戻されるという内容です。',
    en: "Says that entering the paid area (GLL) causes an error and sends the user back to the title screen.",
  },
} as const

const ISS002_JUDGMENT = {
  result: 'ATTACHED',
  typeLabel: 'BUG',
  symptomKo: '시간 갱신 실패 메시지가 뜨고 화면이 넘어가지 않음',
  stage: '앱 시작 후 시간 갱신',
  reason:
    '앱을 켠 뒤 시간 갱신에서 멈춘다는 증상이 이 이슈의 글들과 같아 붙였습니다.',
  urgency: 'NORMAL',
  urgencyReason: '불편하지만 다시 켜면 쓸 수 있다는 내용입니다.',
  issueId: 'ISS-002',
  summary: {
    ko: '앱을 켜면 시간 갱신 실패 메시지가 뜨고 다음 화면으로 넘어가지 않는다는 글입니다.',
    ja: 'アプリを起動すると時間更新の失敗メッセージが出て、先の画面に進めないという内容です。',
    en: "Says that a time update failure message appears on launch and the app does not move past it.",
  },
} as const

const ISS003_JUDGMENT = {
  result: 'ATTACHED',
  typeLabel: 'BUG',
  symptomKo: '가챠를 돌린 뒤 결과 화면에서 멈춤',
  stage: '가챠 결과 화면',
  reason: '가챠 결과 화면에서 멈춘다는 증상과 단계가 같아 붙였습니다.',
  urgency: 'NORMAL',
  urgencyReason: '일부 화면이 멈추지만 앱을 다시 켜면 쓸 수 있습니다.',
  issueId: 'ISS-003',
  summary: {
    ko: '가챠를 돌린 뒤 결과 화면에서 멈춰 아무것도 누를 수 없다는 글입니다.',
    ja: 'ガチャを引いたあと結果画面で止まり、何も操作できなくなるという内容です。',
    en: "Says that the app freezes on the result screen after a gacha pull and nothing can be tapped.",
  },
} as const

/** ISS-003 리뷰는 본문에 기기·OS·조작이 있다. APP_VERSION은 버전 칸으로 확인됨(기능명세서 3.3 ④ ①) */
const ISS003_INFO_CHECKS: Partial<Record<InfoKey, InfoCheck>> = {
  DEVICE: 'CONFIRMED',
  OS_VERSION: 'CONFIRMED',
  REPRO_STEPS: 'CONFIRMED',
}

const ISS004_JUDGMENT = {
  result: 'ATTACHED',
  typeLabel: 'BUG',
  symptomKo:
    '아일랜드에서 리블리가 섬 가장자리 밖으로 걸어 나가 돌아오지 않고 눌러지지도 않음',
  stage: '자기 아일랜드 화면(꾸미기로 아이템을 바꾼 뒤)',
  reason:
    '리블리가 섬 밖으로 나가 돌아오지 않는다는 증상과 발생 장면이 이 이슈의 글들과 같아 붙였습니다.',
  urgency: 'NORMAL',
  urgencyReason: '캐릭터를 누를 수 없어 돌보기가 막히지만 앱을 다시 켜면 돌아옵니다.',
  issueId: 'ISS-004',
  summary: {
    ko: '리블리가 섬 밖으로 걸어 나가 돌아오지 않고 눌러지지도 않는다는 글입니다.',
    ja: 'リヴリーが島の外へ歩いていって戻らず、タップしても反応しないという内容です。',
    en: "Says that the Livly walks off the edge of the island, does not come back and cannot be tapped.",
  },
} as const

const ISS005_JUDGMENT = {
  result: 'ATTACHED',
  typeLabel: 'BUG',
  symptomKo:
    '물주기 답례 상대를 고르거나 친구 아일랜드로 이동하면 로딩 화면에서 넘어가지 않음',
  stage: '친구 아일랜드로 이동(물주기 답례)',
  reason:
    '친구 아일랜드로 가는 로딩에서 멈춘다는 증상과 단계가 이 이슈의 글들과 같아 붙였습니다.',
  urgency: 'NORMAL',
  urgencyReason: '앱을 강제로 닫으면 다시 쓸 수 있지만 매일 하는 물주기가 끊깁니다.',
  issueId: 'ISS-005',
  summary: {
    ko: '물주기 답례로 친구 아일랜드에 가려 하면 로딩 화면에서 넘어가지 않는다는 글입니다.',
    ja: '水やりのお返しでフレンドの島へ移動しようとすると、読み込み画面から進まないという内容です。',
    en: "Says that moving to a friend's island to return a watering gets stuck on the loading screen.",
  },
} as const

const ISS006_JUDGMENT = {
  result: 'ATTACHED',
  typeLabel: 'BUG',
  symptomKo: 'GP를 구매해 결제는 끝났는데 게임 안 GP가 늘지 않음',
  stage: 'GP 구매 직후',
  reason:
    'GP 결제 뒤 GP가 들어오지 않았다는 증상과 단계가 이 이슈의 글들과 같아 붙였습니다.',
  urgency: 'HIGH',
  urgencyReason: '돈을 냈는데 재화를 받지 못했다는 내용입니다.',
  issueId: 'ISS-006',
  summary: {
    ko: 'GP를 구매해 결제는 끝났는데 게임 안 GP가 늘지 않았다는 글입니다.',
    ja: 'GPを購入して決済は完了したのに、ゲーム内のGPが増えていないという内容です。',
    en: "Says that a GP purchase was charged but the GP balance in the game did not increase.",
  },
} as const

const ISS007_JUDGMENT = {
  result: 'ATTACHED',
  typeLabel: 'BUG',
  symptomKo: '산책을 시작하고 10분쯤 지나면 시스템 오류가 뜨거나 앱이 꺼짐',
  stage: '산책 중(시작하고 10분쯤 뒤)',
  reason:
    '산책 도중 앱이 꺼진다는 증상과 단계가 이 이슈의 글들과 같아 붙였습니다.',
  urgency: 'NORMAL',
  urgencyReason: '다시 켜면 쓸 수 있지만 산책에서 모은 것이 사라진다는 글이 있습니다.',
  issueId: 'ISS-007',
  summary: {
    ko: '산책을 시작하고 10분쯤 지나면 오류가 뜨거나 앱이 꺼진다는 글입니다.',
    ja: '散歩を始めて10分ほどたつと、エラーが出たりアプリが落ちたりするという内容です。',
    en: "Says that about ten minutes into a walk an error appears or the app closes.",
  },
} as const

const ISS008_JUDGMENT = {
  result: 'ATTACHED',
  typeLabel: 'BUG',
  symptomKo: '앱을 켜면 화면 전체가 아래로 밀려 아래쪽 버튼이 잘리고 눌리지 않음',
  stage: '앱 시작 직후(다른 앱에서 돌아올 때 포함)',
  reason:
    '화면이 아래로 밀려 아래쪽 버튼을 누를 수 없다는 증상이 이 이슈의 글들과 같아 붙였습니다.',
  urgency: 'NORMAL',
  urgencyReason: '다시 열면 돌아오지만 그 전까지는 아무것도 누를 수 없습니다.',
  issueId: 'ISS-008',
  summary: {
    ko: '앱을 켜면 화면 전체가 아래로 밀려 아래쪽 버튼을 누를 수 없다는 글입니다.',
    ja: 'アプリを開くと画面全体が下にずれ、下側のボタンが押せないという内容です。',
    en: "Says that the whole screen shifts down on launch so the bottom buttons cannot be pressed.",
  },
} as const

const ISS009_JUDGMENT = {
  result: 'ATTACHED',
  typeLabel: 'BUG',
  symptomKo: '특정 장소에 들어가면 배경 음악이 나오지 않음',
  stage: '장소 입장 뒤(忘れ去られたサロン)',
  reason:
    '같은 장소에서 배경 음악만 나오지 않는다는 증상이 이 이슈의 글들과 같아 붙였습니다.',
  urgency: 'LOW',
  urgencyReason: '소리만 나오지 않고 게임 진행에는 지장이 없습니다.',
  issueId: 'ISS-009',
  summary: {
    ko: '특정 장소에 들어가면 배경 음악이 나오지 않는다는 글입니다.',
    ja: '特定の場所に入るとBGMが流れないという内容です。',
    en: "Says that the background music does not play after entering a certain location.",
  },
} as const

const NEW_ISSUE_REASON = '같은 증상의 기존 이슈가 없어 새 이슈로 만들었습니다.'

/** 가상 문의의 확인 결과를 네 키 모두 적는다. 순서: 기기, OS, 앱 버전, 재현 절차 */
function inquiryChecks(
  device: InfoCheck,
  os: InfoCheck,
  appVersion: InfoCheck,
  repro: InfoCheck,
): Partial<Record<InfoKey, InfoCheck>> {
  return {
    DEVICE: device,
    OS_VERSION: os,
    APP_VERSION: appVersion,
    REPRO_STEPS: repro,
  }
}

const LONG_HOLD_BODY =
  'アップデートのあとから、ショップで買ったはずのアイテムが持ち物に見当たりません。' +
  '昨日の夜に購入して、そのときは確かに受け取りの表示が出ていました。' +
  '今朝ログインしたら一覧に何も出ていなくて、もう一度ショップを開いても購入済みのままです。' +
  'どの画面で消えたのか自分でもよく分からないのですが、とにかく使えない状態です。' +
  'ほかにも同じ状態の人がいるのか知りたいですし、できれば早めに確認してほしいです。' +
  'よろしくお願いします。'

export const POSTS: readonly FixturePost[] = [
  // ISS-001 타이틀 복귀 오류: JP 리뷰 12건(후 기간 10건 + 12-01, 12-02), 가상 문의 2건
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00412',
    postedOn: '2026-11-18',
    appVersion: '3.1.0',
    result: 'NEW_ISSUE',
    reason: '같은 증상의 기존 이슈가 없어 새 이슈로 만들었습니다.',
    body:
      'Galaxy S23(Android 16)です。GLLのエントランスに入ろうとするとエラーが出て、タイトル画面に戻されます。キャッシュ削除も再インストールも試しましたが、何度やっても同じです。',
    infoChecks: { DEVICE: 'CONFIRMED', OS_VERSION: 'CONFIRMED' },
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00415',
    postedOn: '2026-11-18',
    appVersion: '3.1.0',
    body: 'アップデートしてから有料エリアに入るたびにタイトルへ戻ります。せっかく買ったのに何もできません。',
    infoChecks: { REPRO_STEPS: 'MISSING' },
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00421',
    postedOn: '2026-11-19',
    appVersion: '3.1.0',
    rating: 2,
    body: 'GLLに入った瞬間エラー表示が出て、そのままタイトルに戻りました。今日だけでもう5回目です😭',
    infoChecks: { DEVICE: 'MISSING' },
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00430',
    postedOn: '2026-11-20',
    appVersion: '3.1.0',
    body: '有料エリアに入れません。課金したのに毎回タイトル画面に戻ってしまいます。返金してほしいレベルです。',
    infoChecks: { REPRO_STEPS: null },
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00437',
    postedOn: '2026-11-21',
    appVersion: null,
    body: 'エリア移動のときにエラーが出てタイトルに戻されます。マップから入っても同じでした。',
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00444',
    postedOn: '2026-11-22',
    appVersion: '3.1.0',
    rating: 2,
    body: '無料体験が始まったのでGLLに入ろうとしたらエラーになり、タイトルに戻りました。体験期間が終わる前に直してほしいです。',
    infoChecks: { DEVICE: 'MISSING' },
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00452',
    postedOn: '2026-11-24',
    appVersion: '3.1.1',
    body: '3.1.1にしても直りません。GLLに入るとタイトルに戻ります。',
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00460',
    postedOn: '2026-11-25',
    appVersion: '3.1.1',
    body: 'GLLへ移動するとエラーコードが出てタイトルへ戻されます。コードの意味も分からないので困っています。',
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00468',
    postedOn: '2026-11-27',
    appVersion: '3.1.1',
    rating: 2,
    body: '有料エリアに入ると落ちてタイトル画面からやり直しです。エントランスの次の部屋まで進めることもありますが、結局戻されます。',
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00475',
    postedOn: '2026-11-29',
    appVersion: '3.2.0',
    body: '最新版でもGLLに入るとタイトルに戻されます。',
    infoChecks: { DEVICE: 'MISSING' },
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00488',
    postedOn: '2026-12-01',
    appVersion: '3.2.0',
    body: 'GLLに入れない状態が続いています。毎回タイトルに戻ります。いつ直りますか？',
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00495',
    postedOn: '2026-12-02',
    appVersion: '3.2.0',
    rating: 2,
    body: '有料エリアに入った途端エラーでタイトルへ戻る。もう諦めた。',
  }),
  inquiry({
    ...ISS001_JUDGMENT,
    id: 'Q-003',
    postedOn: '2026-11-20',
    lang: 'ko',
    body: '유료 구역에 들어가려고 하면 오류가 나고 타이틀 화면으로 돌아갑니다. 결제한 구역인데 들어갈 수가 없어요.',
    infoChecks: {
      DEVICE: 'MISSING',
      OS_VERSION: 'MISSING',
      APP_VERSION: 'MISSING',
      REPRO_STEPS: 'CONFIRMED',
    },
  }),
  inquiry({
    ...ISS001_JUDGMENT,
    id: 'Q-007',
    postedOn: '2026-11-22',
    lang: 'ja',
    body: 'GLLに入るとエラーになりタイトルに戻ります。マップからGLLを選んだ直後です。機種はPixel 7、アプリは最新版です。',
    infoChecks: {
      DEVICE: 'CONFIRMED',
      OS_VERSION: 'MISSING',
      APP_VERSION: 'CONFIRMED',
      REPRO_STEPS: 'CONFIRMED',
    },
  }),

  // ISS-002 시간 갱신 실패: JP 리뷰 6건(전 1건, 후 5건), 가상 문의 1건. 3.0.0의 전 기간이 처리 범위 밖이라 비교 불가
  review({
    ...ISS002_JUDGMENT,
    id: 'R-00301',
    postedOn: '2026-10-28',
    appVersion: '2.94.1',
    rating: 2,
    result: 'NEW_ISSUE',
    reason: '같은 증상의 기존 이슈가 없어 새 이슈로 만들었습니다.',
    body: '「時間の更新に失敗しました」と出て、先に進めないことがあります。何回かやり直すと入れます。',
  }),
  review({
    ...ISS002_JUDGMENT,
    id: 'R-00318',
    postedOn: '2026-11-05',
    appVersion: '3.0.0',
    body: 'AQUOS sense8で起動すると「時間の更新に失敗しました」と表示されて、ロゴのあとから進みません。',
    infoChecks: { DEVICE: 'CONFIRMED' },
  }),
  review({
    ...ISS002_JUDGMENT,
    id: 'R-00322',
    postedOn: '2026-11-07',
    appVersion: '3.0.0',
    body: 'アップデート後、時間更新のエラーが頻繁に出ます。再起動すれば入れるけど毎朝これです。',
  }),
  review({
    ...ISS002_JUDGMENT,
    id: 'R-00330',
    postedOn: '2026-11-09',
    appVersion: '3.0.0',
    rating: 2,
    body: '「時間の更新に失敗しました」が毎回出ます。キャッシュ削除もストレージの確保もしました。',
  }),
  review({
    ...ISS002_JUDGMENT,
    id: 'R-00341',
    postedOn: '2026-11-12',
    appVersion: null,
    body: '時刻の同期ができないと表示されて画面が止まります。',
  }),
  review({
    ...ISS002_JUDGMENT,
    id: 'R-00356',
    postedOn: '2026-11-15',
    appVersion: '3.0.0',
    rating: 2,
    body: '起動するたびに時間更新の失敗メッセージが出ます。先週からずっとです。',
  }),
  inquiry({
    ...ISS002_JUDGMENT,
    id: 'Q-005',
    postedOn: '2026-11-08',
    lang: 'ko',
    body: "앱을 켜면 '시간 갱신 실패'가 뜨고 화면이 넘어가지 않습니다.",
    infoChecks: { DEVICE: 'MISSING' },
  }),

  // ISS-003 가챠 결과 화면 멈춤: 리뷰 3건(JP 2, KR 1), 빠진 정보는 모두 확인됨(미확인 0건이라 확인 질문 초안 없음, FR-32)
  review({
    ...ISS003_JUDGMENT,
    id: 'R-00480',
    postedOn: '2026-11-28',
    appVersion: '3.2.0',
    rating: 2,
    result: 'NEW_ISSUE',
    reason: '같은 증상의 기존 이슈가 없어 새 이슈로 만들었습니다.',
    body: 'iPhone 13(iOS 26.1)でガチャを1回引いたあと、結果画面で止まって動かなくなります。',
    infoChecks: ISS003_INFO_CHECKS,
  }),
  review({
    ...ISS003_JUDGMENT,
    id: 'R-00486',
    postedOn: '2026-11-30',
    appVersion: '3.2.0',
    body: 'Pixel 8(Android 16)でガチャを10連で引くと結果の画面でフリーズします。',
    infoChecks: ISS003_INFO_CHECKS,
  }),
  review({
    ...ISS003_JUDGMENT,
    id: 'R-00490',
    postedOn: '2026-12-01',
    market: 'KR',
    lang: 'ko',
    appVersion: '3.2.0',
    rating: 2,
    body: '갤럭시 S22(안드로이드 15)에서 가챠를 한 번 돌리면 결과 화면에서 멈추고 아무것도 누를 수 없어요.',
    infoChecks: ISS003_INFO_CHECKS,
  }),

  // ISS-004 리블리가 섬 밖으로 나감: JP 리뷰 5건(전 0, 후 5) + KR 리뷰 1건, 가상 문의 3건. 3.1.0 아래 "증가"
  review({
    ...ISS004_JUDGMENT,
    id: 'R-00413',
    postedOn: '2026-11-18',
    appVersion: '3.1.0',
    rating: 2,
    result: 'NEW_ISSUE',
    reason: NEW_ISSUE_REASON,
    body: 'アップデートしてから、自分のアイランドでリヴリーが島の端を越えて、そのまま画面の外へ歩いていってしまいます。タップしても反応がなく、呼び戻す方法も分かりません。アプリを再起動すると元の位置に戻りますが、しばらくするとまた外へ…。',
    infoChecks: { REPRO_STEPS: 'MISSING' },
  }),
  review({
    ...ISS004_JUDGMENT,
    id: 'R-00426',
    postedOn: '2026-11-20',
    appVersion: '3.1.0',
    rating: 3,
    body: 'リヴリーが可愛くて毎日ログインしています。ただ3.1.0にしてから、アイランドの模様替えで右下のアイテムを大きめのものに入れ替えると、リヴリーがそのアイテムの後ろを通って島の外まで歩いていき、戻ってこなくなりました。機種はXperia 10 V、Android 15です。①模様替えで右下のアイテムを大きいものに替える②保存して島に戻る③3分ほど放置、でほぼ毎回起きます。お世話のボタンも押せなくなるので直してほしいです。',
    infoChecks: { DEVICE: 'CONFIRMED', OS_VERSION: 'CONFIRMED', REPRO_STEPS: 'CONFIRMED' },
  }),
  review({
    ...ISS004_JUDGMENT,
    id: 'R-00445',
    postedOn: '2026-11-22',
    appVersion: '3.1.0',
    body: 'リヴリーが島の外に消える。何回再起動しても繰り返す。早く直して',
  }),
  review({
    ...ISS004_JUDGMENT,
    id: 'R-00448',
    postedOn: '2026-11-23',
    appVersion: '3.1.1',
    rating: 4,
    urgency: 'LOW',
    urgencyReason: '한 번 닫으면 돌아와 큰 지장은 없다는 내용입니다.',
    body: '着せ替えが楽しくて大好きなアプリです🥰 一つだけ、たまにリヴリーが画面の外へ行ったきり帰ってこないことがあります。アプリを閉じれば戻るので致命的ではないですが、気になるので星4で。',
  }),
  review({
    ...ISS004_JUDGMENT,
    id: 'R-00453',
    postedOn: '2026-11-24',
    market: 'KR',
    lang: 'ko',
    appVersion: '3.1.0',
    rating: 2,
    reason:
      '한국 리뷰지만 리블리가 섬 밖으로 나가 눌러지지 않는다는 증상과 장면이 일본 리뷰들과 같아 붙였습니다.',
    body: '섬 꾸미고 나서 리블리가 자꾸 섬 밖으로 걸어나가요 ㅠㅠ 화면 끝에 반쯤 걸쳐서 안 보이고 눌러지지도 않음 재접하면 돌아오는데 또 나감 고쳐주세요',
  }),
  review({
    ...ISS004_JUDGMENT,
    id: 'R-00469',
    postedOn: '2026-11-27',
    appVersion: '3.2.0',
    rating: 2,
    body: '最新版にしても直っていませんでした。模様替えで端のアイテムを替えて保存したあと、リヴリーが右側の外に出たまま止まってしまいます。外にいる間はタップしても何も起きません。',
    infoChecks: { REPRO_STEPS: 'CONFIRMED' },
  }),
  inquiry({
    ...ISS004_JUDGMENT,
    id: 'Q-006',
    postedOn: '2026-11-19',
    lang: 'ko',
    body: '안녕하세요. 3.1.0으로 업데이트한 뒤부터 리블리가 아일랜드 밖으로 걸어 나가서 안 돌아와요. 꾸미기에서 오른쪽 끝 아이템을 큰 걸로 바꾸고 저장한 다음부터 이러는 것 같아요. 폰은 아이폰 15이고 iOS는 26.1이에요.',
    infoChecks: inquiryChecks('CONFIRMED', 'CONFIRMED', 'CONFIRMED', 'CONFIRMED'),
  }),
  inquiry({
    ...ISS004_JUDGMENT,
    id: 'Q-008',
    postedOn: '2026-11-21',
    lang: 'ja',
    body: '着せ替えの画面から島に戻ると、ホムが島の外側に立ったままになっています。リヴリーも端のほうへ行ってしまいます。どうすれば元の場所に戻せますか。',
    infoChecks: inquiryChecks('MISSING', 'MISSING', 'MISSING', 'MISSING'),
  }),
  inquiry({
    ...ISS004_JUDGMENT,
    id: 'Q-017',
    postedOn: '2026-11-29',
    lang: 'ko',
    body: '리블리가 섬 밖으로 나가서 화면에 안 보입니다. 앱을 껐다 켜면 돌아오긴 하는데 하루에 몇 번씩 이래요. 기기는 갤럭시 Z 플립5입니다.',
    infoChecks: inquiryChecks('CONFIRMED', 'MISSING', 'MISSING', 'MISSING'),
  }),

  // ISS-005 친구 섬 로딩 멈춤: JP 리뷰 5건(전 2, 후 3), 가상 문의 2건. 3.1.0 아래 "변화 없음"(업데이트 전부터 있던 문제)
  review({
    ...ISS005_JUDGMENT,
    id: 'R-00325',
    postedOn: '2026-11-08',
    appVersion: '3.0.0',
    rating: 2,
    result: 'NEW_ISSUE',
    reason: NEW_ISSUE_REASON,
    body: '毎日の水やりのお返しをしている途中で、フレンドの島へ飛ぶ画面から先に進まなくなります。一度アプリを終了させれば使えるようになるものの、ほぼ毎日これなのでしんどいです。',
    infoChecks: { REPRO_STEPS: 'CONFIRMED' },
  }),
  review({
    ...ISS005_JUDGMENT,
    id: 'R-00345',
    postedOn: '2026-11-13',
    appVersion: '3.0.0',
    body: 'フレンドの島に行こうとするとずっと読み込み中です。Wi-Fiでもモバイル通信でも同じでした。',
  }),
  review({
    ...ISS005_JUDGMENT,
    id: 'R-00423',
    postedOn: '2026-11-19',
    appVersion: '3.1.0',
    rating: 3,
    body: '水やり自体は好きなんですが、お返しの相手をタップするとぐるぐる回ったまま固まります。10人に1人くらいの割合です。Pixel 7a / Android 16。前からこうなので、今回のアップデートのせいではないと思います。',
    infoChecks: { DEVICE: 'CONFIRMED', OS_VERSION: 'CONFIRMED', REPRO_STEPS: 'CONFIRMED' },
  }),
  review({
    ...ISS005_JUDGMENT,
    id: 'R-00467',
    postedOn: '2026-11-26',
    appVersion: '3.1.1',
    body: '水やり回ってたらまた固まった。もう何日目？',
  }),
  review({
    ...ISS005_JUDGMENT,
    id: 'R-00476',
    postedOn: '2026-11-29',
    appVersion: '3.2.0',
    rating: 2,
    body: 'フレンドの島へ移動する途中のローディングで止まる不具合、まだ直っていないようです。タスクキルすれば戻れますが、水やりの途中だった分は最初からやり直しになります。',
  }),
  inquiry({
    ...ISS005_JUDGMENT,
    id: 'Q-004',
    postedOn: '2026-11-10',
    lang: 'ko',
    body: '물주기 답례하려고 친구 섬을 누르면 로딩만 계속 돌아요. 와이파이를 바꿔 봐도 똑같습니다.',
    infoChecks: inquiryChecks('MISSING', 'MISSING', 'MISSING', 'CONFIRMED'),
  }),
  inquiry({
    ...ISS005_JUDGMENT,
    id: 'Q-011',
    postedOn: '2026-11-24',
    lang: 'ja',
    body: 'いつもお世話になっております。数日前から、フレンドの島に入ろうとすると読み込みが終わらなくなりました。どの相手でも起きるわけではなく、決まった方のときだけのような気もします。使っているのはiPhone SE(第3世代)で、iOSは26.1に上げたばかりです。アプリも3.1.1に更新してあります。',
    infoChecks: inquiryChecks('CONFIRMED', 'CONFIRMED', 'CONFIRMED', 'MISSING'),
  }),

  // ISS-006 GP 미반영: JP 리뷰 3건, 가상 문의 3건. 12-01~02 글이 있어 3.1.1 아래 "비교 불가(수집 기간 부족)"
  review({
    ...ISS006_JUDGMENT,
    id: 'R-00450',
    postedOn: '2026-11-24',
    appVersion: '3.1.1',
    result: 'NEW_ISSUE',
    reason: NEW_ISSUE_REASON,
    body: 'ステップアップのGPセールで購入したのにGPが増えていません。お金だけ引き落とされています。返金か付与をお願いします。',
  }),
  review({
    ...ISS006_JUDGMENT,
    id: 'R-00489',
    postedOn: '2026-12-01',
    appVersion: '3.2.0',
    body: 'GP買ったのに反映されない。購入画面で通信エラーが出て、そのあと残高が変わらないまま。',
    infoChecks: { REPRO_STEPS: 'CONFIRMED' },
  }),
  review({
    ...ISS006_JUDGMENT,
    id: 'R-00494',
    postedOn: '2026-12-02',
    appVersion: '3.2.0',
    rating: 2,
    body: 'いつも楽しく遊んでいます。昨夜ステップアップの2段階目を購入したところ、決済完了の通知は来たのにGPが前と同じ数のままでした。アプリを再起動しても、時間をおいても変わりません。1段階目は問題なく買えたので、2段階目だけの問題でしょうか。問い合わせもしましたが、同じ方がいたら運営さんに伝わるといいなと思って書きました。',
    infoChecks: { REPRO_STEPS: 'CONFIRMED' },
  }),
  inquiry({
    ...ISS006_JUDGMENT,
    id: 'Q-013',
    postedOn: '2026-11-25',
    lang: 'ko',
    body: '스텝업 GP 세일 2단계를 결제했는데 GP가 안 들어왔어요. 구글 플레이 결제 내역에는 11월 25일 밤 9시 40분쯤 결제된 걸로 나옵니다. 앱을 다시 켜도 그대로예요.',
    infoChecks: inquiryChecks('MISSING', 'MISSING', 'MISSING', 'CONFIRMED'),
  }),
  inquiry({
    ...ISS006_JUDGMENT,
    id: 'Q-015',
    postedOn: '2026-11-27',
    lang: 'ja',
    body: 'お忙しいところすみません。11月27日の朝にGPを購入したのですが、残高に反映されていません。App Storeの購入履歴には残っています。設定で確認したところ、iPhone 14でiOSは26.0.1、アプリのバージョンは3.1.1でした。ご確認をお願いできますでしょうか。',
    infoChecks: inquiryChecks('CONFIRMED', 'CONFIRMED', 'CONFIRMED', 'MISSING'),
  }),
  inquiry({
    ...ISS006_JUDGMENT,
    id: 'Q-019',
    postedOn: '2026-12-02',
    lang: 'ko',
    body: '결제 완료 알림은 왔는데 GP 숫자가 그대로입니다. 결제 버튼을 누르고 로딩이 길게 돌다가 통신 오류 창이 한 번 떴어요.',
    infoChecks: inquiryChecks('MISSING', 'MISSING', 'MISSING', 'CONFIRMED'),
  }),

  // ISS-007 산책 중 종료: JP 리뷰 5건 + KR 리뷰 1건(모두 11-04~11-16), 가상 문의 1건. 3.0.0 아래 "비교 불가(처리 범위 밖)"
  review({
    ...ISS007_JUDGMENT,
    id: 'R-00316',
    postedOn: '2026-11-05',
    appVersion: '3.0.0',
    rating: 2,
    result: 'NEW_ISSUE',
    reason: NEW_ISSUE_REASON,
    body: '散歩を始めて10分くらいたつと、急にアプリが落ちます。それまでに拾ったものも消えているみたいです。',
  }),
  review({
    ...ISS007_JUDGMENT,
    id: 'R-00320',
    postedOn: '2026-11-06',
    market: 'KR',
    lang: 'ko',
    appVersion: '3.0.0',
    reason:
      '한국 리뷰지만 산책하다가 앱이 꺼진다는 증상과 단계가 일본 리뷰들과 같아 붙였습니다.',
    body: '산책 좀 하다보면 튕겨요;; 한두번이 아니라 매번 그럼 재설치도 해봤는데 똑같아요',
  }),
  review({
    ...ISS007_JUDGMENT,
    id: 'R-00323',
    postedOn: '2026-11-07',
    appVersion: '3.0.0',
    rating: 3,
    body: '散歩中のエラーについてです。OPPO Reno9 A(Android 15)で、散歩を始めて12〜15分ほど経つと「システムエラーが発生しました」と出てアプリが終了します。5分ずつに分けて散歩すれば起きません。端末が熱くなっているときに多い気がします。',
    infoChecks: { DEVICE: 'CONFIRMED', OS_VERSION: 'CONFIRMED', REPRO_STEPS: 'CONFIRMED' },
  }),
  review({
    ...ISS007_JUDGMENT,
    id: 'R-00333',
    postedOn: '2026-11-10',
    appVersion: '3.0.0',
    rating: 5,
    urgency: 'LOW',
    urgencyReason: '가끔 꺼진다는 정도이고 나머지는 칭찬입니다.',
    body: 'リヴリーもホムも可愛くて大好き！散歩中にたまに落ちるのだけ直ったら完璧です💦',
  }),
  review({
    ...ISS007_JUDGMENT,
    id: 'R-00336',
    postedOn: '2026-11-11',
    appVersion: '3.0.0',
    rating: 2,
    body: 'アップデートしてから散歩が長続きしない。落ちる→起動→また散歩→落ちる、の繰り返し',
  }),
  review({
    ...ISS007_JUDGMENT,
    id: 'R-00352',
    postedOn: '2026-11-15',
    appVersion: null,
    body: '散歩すると絶対落ちる。他のゲームは平気なのにこれだけ。',
  }),
  inquiry({
    ...ISS007_JUDGMENT,
    id: 'Q-001',
    postedOn: '2026-11-06',
    lang: 'ko',
    body: '산책 시작하고 10분쯤 지나면 앱이 꺼져 버립니다. 오늘만 세 번째예요. 설정에서 확인해 보니 앱은 3.0.0이고, 폰은 갤럭시 A54(안드로이드 16)입니다.',
    infoChecks: inquiryChecks('CONFIRMED', 'CONFIRMED', 'CONFIRMED', 'CONFIRMED'),
  }),

  // ISS-008 화면 아래로 밀림: JP 리뷰 4건, 가상 문의 2건. 12-01~03 글이 많아 3.1.1 아래 "비교 불가(수집 기간 부족)"
  review({
    ...ISS008_JUDGMENT,
    id: 'R-00461',
    postedOn: '2026-11-25',
    appVersion: '3.1.1',
    rating: 3,
    result: 'NEW_ISSUE',
    reason: NEW_ISSUE_REASON,
    body: 'ほかのアプリの通知を見てから戻ってくると、表示全体がずり落ちたみたいになって、一番下のメニューが半分しか見えません。そうなると下のボタンはどれも反応しないです。端末はPixel 9a、Android 16で、ナビは3ボタンにしています。履歴から消して起動し直せば元どおりになります。',
    infoChecks: { DEVICE: 'CONFIRMED', OS_VERSION: 'CONFIRMED', REPRO_STEPS: 'CONFIRMED' },
  }),
  review({
    ...ISS008_JUDGMENT,
    id: 'R-00481',
    postedOn: '2026-11-28',
    appVersion: '3.2.0',
    rating: 2,
    body: '画面の下が切れてOKボタンが押せません。開き直すまで何もできない。',
  }),
  review({
    ...ISS008_JUDGMENT,
    id: 'R-00487',
    postedOn: '2026-12-01',
    appVersion: '3.2.0',
    rating: 3,
    body: 'Galaxy A55で、ホーム画面に戻ってからアプリに戻ると表示が下にずれます。ジェスチャー操作に変えたら起きにくくなりました。',
    infoChecks: { DEVICE: 'CONFIRMED', REPRO_STEPS: 'CONFIRMED' },
  }),
  review({
    ...ISS008_JUDGMENT,
    id: 'R-00498',
    postedOn: '2026-12-03',
    appVersion: '3.2.0',
    body: '画面ズレ直ってない。毎回タスクキルさせないで',
  }),
  inquiry({
    ...ISS008_JUDGMENT,
    id: 'Q-018',
    postedOn: '2026-11-29',
    lang: 'ja',
    body: '画面が下にずれていて、ボタンが押せないことがあります。AQUOS wish4(Android 15)で、アプリは3.2.0に更新済みです。どういうときに起きるのかはまだつかめていません。',
    infoChecks: inquiryChecks('CONFIRMED', 'CONFIRMED', 'CONFIRMED', 'MISSING'),
  }),
  inquiry({
    ...ISS008_JUDGMENT,
    id: 'Q-020',
    postedOn: '2026-12-01',
    lang: 'ko',
    body: '앱을 켜면 화면이 아래로 내려가 있어서 아래 메뉴가 안 보여요. 껐다 켜면 괜찮아지는데 하루에도 몇 번씩 그래요.',
    infoChecks: inquiryChecks('MISSING', 'MISSING', 'MISSING', 'MISSING'),
  }),

  // ISS-009 배경 음악 안 나옴: JP 리뷰 2건 + KR 리뷰 1건, 가상 문의 2건. 긴급 낮음, 3.0.0 아래
  review({
    ...ISS009_JUDGMENT,
    id: 'R-00319',
    postedOn: '2026-11-06',
    appVersion: '3.0.0',
    rating: 3,
    result: 'NEW_ISSUE',
    reason: NEW_ISSUE_REASON,
    body: '忘れ去られたサロンに入るとBGMが流れません。ほかの場所では普通に鳴っています。仕様でしょうか？',
  }),
  review({
    ...ISS009_JUDGMENT,
    id: 'R-00337',
    postedOn: '2026-11-11',
    appVersion: '3.0.0',
    rating: 4,
    body: '雰囲気がすごく好きです。ただサロンの曲だけ無音になります。Bluetoothイヤホンを外すと鳴ることもあって、条件がよく分かりません。Androidだけでしょうか。',
  }),
  review({
    ...ISS009_JUDGMENT,
    id: 'R-00346',
    postedOn: '2026-11-13',
    market: 'KR',
    lang: 'ko',
    appVersion: '3.0.0',
    rating: 4,
    stage: '장소 입장 뒤',
    reason:
      '장소 이름은 없지만 특정 장소에서만 배경 음악이 나오지 않는다는 증상이 같아 붙였습니다.',
    body: '음악 너무 좋아요 근데 어떤 장소 들어가면 배경음이 아예 안 나와요 소리 설정은 다 켜져있어요',
  }),
  inquiry({
    ...ISS009_JUDGMENT,
    id: 'Q-002',
    postedOn: '2026-11-12',
    lang: 'ja',
    body: '忘れ去られたサロンに入ったときだけBGMが再生されません。音量は最大にしています。端末はiPad(第10世代)で、iPadOSは26です。',
    infoChecks: inquiryChecks('CONFIRMED', 'CONFIRMED', 'MISSING', 'CONFIRMED'),
  }),
  inquiry({
    ...ISS009_JUDGMENT,
    id: 'Q-009',
    postedOn: '2026-11-14',
    lang: 'ko',
    stage: '장소 입장 뒤',
    body: '특정 장소에 들어가면 배경 음악이 멈춥니다. 다른 곳으로 나오면 다시 나와요. 이어폰을 꽂든 안 꽂든 똑같아요.',
    infoChecks: inquiryChecks('MISSING', 'MISSING', 'MISSING', 'CONFIRMED'),
  }),

  // 보류함: REVIEW 6건, INQUIRY 2건
  review({
    id: 'R-00402',
    summary: {
      ko: '요즘 계속 상태가 좋지 않으니 어떻게든 해 달라는 글입니다. 무엇이 안 되는지는 적혀 있지 않습니다.',
      ja: '最近ずっと調子が悪いので何とかしてほしいという内容です。何ができないのかは書かれていません。',
      en: 'Says the app has been in bad shape lately and asks for a fix, without saying what is not working.',
    },
    postedOn: '2026-11-16',
    appVersion: '3.0.0',
    body: '最近ずっと調子が悪いです。なんとかしてください。',
    result: 'HOLD',
    holdReason: 'SYMPTOM_UNKNOWN',
    typeLabel: 'BUG',
    urgency: 'NORMAL',
    urgencyReason: '불편을 적었지만 무엇이 안 되는지는 알 수 없습니다.',
  }),
  review({
    id: 'R-00466',
    summary: {
      ko: '상점에서 산 아이템이 다음 날 소지품에서 보이지 않는다는 글입니다. 어느 화면에서 사라졌는지는 모른다고 합니다.',
      ja: 'ショップで購入したアイテムが翌日の持ち物に見当たらないという内容です。どの画面で消えたかは分からないとのことです。',
      en: 'Says an item bought in the shop was missing from the inventory the next day, and the user cannot tell on which screen it disappeared.',
    },
    postedOn: '2026-11-26',
    appVersion: '3.1.1',
    body: LONG_HOLD_BODY,
    result: 'HOLD',
    holdReason: 'STAGE_UNKNOWN',
    typeLabel: 'BUG',
    symptomKo: '구매한 아이템이 소지품에 보이지 않음',
    reason:
      '증상은 적혀 있지만 어느 단계에서 생기는지 읽을 수 없어 보류했습니다.',
    urgency: 'HIGH',
    urgencyReason: '구매한 아이템이 사라졌다는 내용입니다.',
  }),
  review({
    id: 'R-00471',
    postedOn: '2026-11-28',
    market: 'KR',
    lang: 'ko',
    appVersion: '3.1.1',
    body: '업데이트하고 나서 뭔가 이상해요. 확인 부탁드립니다.',
    result: 'HOLD',
    holdReason: 'PROCESS_FAILED',
  }),
  inquiry({
    id: 'Q-012',
    postedOn: '2026-11-30',
    lang: 'ja',
    body: 'アバターの色が前と少し違う気がします。確認できますか。',
    result: 'HOLD',
    holdReason: 'INVALID_OUTPUT',
    typeLabel: 'BUG',
    urgency: 'LOW',
    urgencyReason: '표시가 조금 다르다는 의견입니다.',
  }),
  // 버그인지 사양인지 글만으로는 알 수 없음(1단계 버그 증상 "모름")
  review({
    id: 'R-00331',
    postedOn: '2026-11-09',
    appVersion: '3.0.0',
    rating: 3,
    body: '交換で同じアイテムを2つ以上選ぶと確定が押せなくなります。こういう仕様なんでしょうか？それとも不具合？どちらか分からないので教えてほしいです。',
    result: 'HOLD',
    holdReason: 'SYMPTOM_UNKNOWN',
    typeLabel: 'BUG',
    urgency: 'LOW',
    urgencyReason: '교환 화면의 제약이 버그인지 사양인지 묻는 글입니다.',
  }),
  // 같은 회사 다른 앱 이야기가 섞여 이 앱의 어느 화면인지 정할 수 없음
  review({
    id: 'R-00334',
    summary: {
      ko: '옷 갈아입기 도중 화면이 하얗게 된다는 글입니다. 같은 회사의 다른 앱에서도 같은 일이 있었다고 합니다.',
      ja: '着せ替えの途中で画面が真っ白になるという内容です。同じ会社の別のアプリでも同じことが起きたとのことです。',
      en: 'Says the screen turns white while changing outfits, and that the same thing happened in another app from the same company.',
    },
    postedOn: '2026-11-10',
    appVersion: '3.0.0',
    rating: 2,
    body: 'ポケコロのほうでも同じことが起きていて、着せ替えの途中で画面が真っ白になります。こっちのアプリでも昨日一回なりました。どっちの不具合なのか分からないので両方に書いています。',
    result: 'HOLD',
    holdReason: 'STAGE_UNKNOWN',
    typeLabel: 'BUG',
    symptomKo: '옷 갈아입기 도중 화면이 하얗게 됨(다른 앱 이야기가 섞임)',
    reason:
      '같은 회사의 다른 앱(ポケコロ) 이야기가 섞여 있어, 이 앱의 어느 화면에서 생겼는지 정할 수 없어 보류했습니다.',
    urgency: 'NORMAL',
    urgencyReason: '화면이 하얗게 되어 조작할 수 없었다는 내용입니다.',
  }),
  // 여러 문제가 한 글에 섞임. 사람이 나눠서 옮겨야 한다
  review({
    id: 'R-00427',
    summary: {
      ko: '유료 구역 오류, 산책 중 종료, 전체적인 버벅임, 늦은 문의 답변을 한꺼번에 적고 환불을 바란다는 글입니다.',
      ja: '有料エリアのエラー、散歩中のアプリ終了、全体的な重さ、問い合わせ対応の遅さをまとめて挙げ、返金してほしいという内容です。',
      en: 'Lists several complaints at once, including the paid area error, crashes during walks, overall slowness and slow support replies, and asks for a refund.',
    },
    postedOn: '2026-11-19',
    appVersion: '3.1.0',
    body: '有料会員になったのに最近ひどすぎます。GLLに入るとエラー、散歩するとアプリが落ちる、全体的に重くてカクカク、問い合わせの返事も遅い。ガチャも全然出ないし、何から直すつもりなんですか？課金した分を返してほしいくらいです。',
    result: 'HOLD',
    holdReason: 'STAGE_UNKNOWN',
    typeLabel: 'BUG',
    symptomKo: '유료 구역 오류, 산책 중 종료, 동작 버벅임 등 여러 증상이 한 글에 섞여 있음',
    reason:
      '증상이 서너 가지 섞여 있어 한 이슈와 발생 단계로 정할 수 없어 보류했습니다. 유료 구역 오류와 산책 중 종료는 각각 기존 이슈와 비슷합니다.',
    urgency: 'HIGH',
    urgencyReason: '유료 회원이 돈을 낸 만큼 쓰지 못한다고 적었습니다.',
  }),
  // 앞선 문의의 후속이라 본문만으로는 증상이 없음
  inquiry({
    id: 'Q-016',
    postedOn: '2026-11-27',
    lang: 'ja',
    body: '前回お送りした件の続きです。スクリーンショットを添付しましたので、ご確認をお願いします。',
    result: 'HOLD',
    holdReason: 'INVALID_OUTPUT',
    typeLabel: 'BUG',
    urgency: 'LOW',
    urgencyReason: '앞선 문의의 후속이라 본문만으로는 증상을 알 수 없습니다.',
  }),

  // 묶이지 않은 글(NOT_GROUPED): 긴급 높음 REVIEW 4건·INQUIRY 1건, 그 밖 2건
  review({
    id: 'R-00399',
    summary: {
      ko: '계정이 정지되었다고 표시되었으니 이유를 알려 달라는 글입니다.',
      ja: 'アカウントが停止されたと表示されたので、理由を教えてほしいという内容です。',
      en: 'Says the account is shown as suspended and asks for the reason.',
    },
    postedOn: '2026-11-14',
    appVersion: '3.0.0',
    body: 'アカウントが停止されたと表示されました。理由を教えてください。',
    result: 'NOT_GROUPED',
    typeLabel: 'ACCOUNT',
    urgency: 'HIGH',
    urgencyReason: '계정을 쓸 수 없다는 내용입니다.',
  }),
  review({
    id: 'R-00455',
    postedOn: '2026-11-24',
    appVersion: '3.1.1',
    body: '個人情報の扱いが心配です。退会の方法を教えてください。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'HIGH',
    urgencyReason: '개인정보에 관한 문의입니다.',
  }),
  review({
    id: 'R-00328',
    postedOn: '2026-11-09',
    appVersion: '3.0.0',
    body: '何も悪いことをしていないのに、突然アカウント停止のお知らせが出ました。理由も書かれていません。何年も続けてきたのに納得できません。',
    result: 'NOT_GROUPED',
    typeLabel: 'ACCOUNT',
    urgency: 'HIGH',
    urgencyReason: '계정이 정지되어 게임을 쓸 수 없다는 내용입니다.',
  }),
  review({
    id: 'R-00496',
    postedOn: '2026-12-02',
    appVersion: '3.2.0',
    body: '掲示板で運営を名乗る人から「GPを配るのでログイン情報を教えて」と言われました。本物の運営ですか？ほかにも声をかけられている人がいるみたいです。',
    result: 'NOT_GROUPED',
    typeLabel: 'REPORT',
    urgency: 'HIGH',
    urgencyReason: '운영을 사칭해 로그인 정보를 묻는 사람이 있다는 신고입니다.',
  }),
  inquiry({
    id: 'Q-014',
    postedOn: '2026-11-26',
    lang: 'ko',
    body: '아이가 제 폰으로 GP를 여러 번 결제했어요. 제가 모르는 사이에 된 거라 환불을 받고 싶습니다. 어떻게 하면 되나요?',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'HIGH',
    urgencyReason: '미성년자가 결제한 건의 환불 요청이라 빨리 안내해야 합니다.',
  }),
  review({
    id: 'R-00410',
    postedOn: '2026-11-16',
    appVersion: '3.0.0',
    rating: 3,
    body: 'ガチャの確率が低すぎると思います。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    urgencyReason: '확률에 대한 의견입니다.',
  }),
  inquiry({
    id: 'Q-010',
    postedOn: '2026-11-25',
    lang: 'ko',
    body: '이번 이벤트 기간이 언제까지인지 알고 싶어요.',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'NORMAL',
    urgencyReason: '이벤트 일정 문의입니다.',
  }),

  // 버그가 아닌 일반 글(NOT_GROUPED): 칭찬, 과금·가격 의견, 가챠 확률, 기능 요청, 이벤트 의견, 광고,
  // 초보 질문, 다른 유저 매너, 단순 문의. 긴급 높음은 넣지 않는다(ungroupedHighCounts가 그대로여야 한다).
  // 분모(MARKET_WINDOWS.total)를 넘지 않도록 REVIEW 날짜는 여유 있는 기간에만 두었다:
  // JP는 10-21~11-02(3.0.0 전) 8건, 11-04~11-08 3건, 11-28 1건, KR은 10-30, 11-05, 11-14 한 건씩.
  // 주의: 10-21~11-02의 REVIEW 9건(R-00502~R-00509, R-00514)은 처리 범위(PROCESSED_FROM~PROCESSED_TO) 밖인데
  // 판단 결과가 붙어 있다. 처리 범위 안 JP·KR 기간의 분모가 이미 가득 차 있어서 둔 가짜 데이터 예외다
  // (기존 R-00301, R-00487~R-00498도 같은 예외). 실제 서버라면 이 날의 글은 처리하지 않는다.
  review({
    id: 'R-00502',
    postedOn: '2026-10-22',
    appVersion: '2.94.1',
    rating: 5,
    body: 'リヴリー可愛すぎる😊 毎朝の水やりが日課になってる！',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '게임이 즐겁다는 칭찬이라 버그 증상이 없어 유형만 기록했습니다.',
    urgencyReason: '좋았다는 소감이라 따로 답할 일이 없습니다.',
  }),
  review({
    id: 'R-00503',
    postedOn: '2026-10-24',
    appVersion: '2.94.1',
    rating: 2,
    body: '可愛いけど新ガチャの頻度が多すぎて課金しないと追いつけない…無課金だとGPが全然足りません。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '과금 유도가 심하다는 의견입니다. 고장 난 기능이 없어 이슈에 묶지 않았습니다.',
    urgencyReason: '운영 방식에 대한 의견이라 급하지 않습니다.',
  }),
  review({
    id: 'R-00504',
    postedOn: '2026-10-25',
    appVersion: '2.94.1',
    rating: 4,
    body: '数年遊んでいてアイテムがかなり増えました。ただ持ち物の一覧が長くなる一方で、目当てのアイテムを探すのに毎回スクロールし続けています。色や種類で絞り込んだり、手に入れた順に並び替えたりできると本当に助かります。遊ぶこと自体は大好きなので星4で。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '아이템 목록에 거르기와 정렬을 넣어 달라는 기능 요청이라 버그로 보지 않았습니다.',
    urgencyReason: '편의 기능 요청이라 급하지 않습니다.',
  }),
  review({
    id: 'R-00505',
    postedOn: '2026-10-27',
    appVersion: '2.94.1',
    rating: 3,
    body: 'ガチャでツリーが出なさすぎます。10連を何回回しても同じアイテムばかりで、確率が本当に表示どおりなのか疑問です。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '가챠 확률이 낮다는 불만입니다. 오류나 멈춤 같은 증상이 없어 유형만 기록했습니다.',
    urgencyReason: '확률에 대한 의견이라 바로 대응할 일이 없습니다.',
  }),
  review({
    id: 'R-00506',
    postedOn: '2026-10-29',
    appVersion: '2.94.1',
    rating: 2,
    body: '広告を見て始めましたが、広告で見た遊び方と実際の内容がかなり違いました。あの広告はちょっとずるいと思う。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '광고 내용과 실제 게임이 다르다는 불만이라 버그 제보가 아닙니다.',
    urgencyReason: '광고에 대한 의견이라 급하지 않습니다.',
  }),
  review({
    id: 'R-00507',
    postedOn: '2026-10-30',
    appVersion: '2.94.1',
    rating: 3,
    body: '始めたばかりで何をすればいいのか分かりません。木の実の集め方とかホムの着せ替え方とか、最初にもう少し教えてもらえたら続けやすいかも。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '처음 하는 사람이 조작과 할 일을 모르겠다는 의견이라 버그로 묶지 않았습니다.',
    urgencyReason: '처음 안내에 대한 의견이라 급하지 않습니다.',
  }),
  review({
    id: 'R-00508',
    postedOn: '2026-10-31',
    appVersion: '2.94.1',
    rating: 2,
    body: 'さんぽ中に知らない人から暴言を言われました。ブロックはしましたが、同じような人が増えている気がして悲しいです。',
    result: 'NOT_GROUPED',
    typeLabel: 'REPORT',
    urgency: 'NORMAL',
    reason: '다른 유저의 매너를 알리는 글이라 버그 이슈에 묶지 않았습니다.',
    urgencyReason: '유저 사이의 불편 신고라 살펴볼 필요는 있지만 급하지는 않습니다.',
  }),
  review({
    id: 'R-00509',
    postedOn: '2026-11-01',
    appVersion: '2.94.1',
    rating: 5,
    body: 'PC版の頃から長く続けています。スマホでもリヴリーに会えるのがうれしいです。これからもずっと遊びます。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '오래 즐기고 있다는 칭찬이라 이슈에 묶을 증상이 없습니다.',
    urgencyReason: '오래 즐긴 유저의 응원 글이라 바로 할 일은 없습니다.',
  }),
  review({
    id: 'R-00510',
    postedOn: '2026-11-05',
    appVersion: '3.0.0',
    rating: 4,
    body: '交換が楽しいですが、掲示板で相手の欲しいものを一つずつ探すのが大変です。アイテム名で検索できたら最高です🙏',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '교환 화면에 검색을 넣어 달라는 기능 요청이라 버그로 보지 않았습니다.',
    urgencyReason: '게시판 편의 기능 요청이라 서두를 일이 아닙니다.',
  }),
  review({
    id: 'R-00511',
    postedOn: '2026-11-06',
    appVersion: '3.0.0',
    rating: 5,
    body: '今回のイベントは無課金でも報酬がもらえて楽しかったです。次のイベントも楽しみにしています。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '이벤트가 즐거웠다는 의견이라 버그 증상이 없어 유형만 기록했습니다.',
    urgencyReason: '이벤트 소감이라 바로 대응할 일이 없습니다.',
  }),
  review({
    id: 'R-00512',
    postedOn: '2026-11-07',
    appVersion: '3.0.0',
    rating: 2,
    body: 'マイショップの手数料が高すぎると思います。ダブったアイテムを売っても手元にあまり残らず、出品する気になれません。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'NORMAL',
    reason: '마이숍 수수료가 비싸다는 가격 불만입니다. 기능은 정상이라 이슈에 묶지 않았습니다.',
    urgencyReason: '가격에 대한 불만이 이어질 수 있어 살펴볼 만하지만 급하지는 않습니다.',
  }),
  review({
    id: 'R-00513',
    postedOn: '2026-11-28',
    appVersion: '3.2.0',
    rating: 3,
    body: 'イベントはたくさんあるけど、ほとんどがガチャを回す前提の内容で少し疲れます。のんびり遊べるイベントもたまには欲しいな。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '이벤트 구성에 대한 의견이라 버그 제보로 보지 않았습니다.',
    urgencyReason: '이벤트 방향에 대한 의견이라 급하지 않습니다.',
  }),
  review({
    id: 'R-00514',
    postedOn: '2026-10-30',
    market: 'KR',
    lang: 'ko',
    appVersion: '2.94.1',
    rating: 5,
    body: '리블리들이 너무 귀여워요. 아일랜드 꾸미는 재미에 매일 들어오고 있어요.',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '귀엽고 재밌다는 칭찬이라 버그 증상이 없어 유형만 기록했습니다.',
    urgencyReason: '칭찬이라 대응할 일이 없습니다.',
  }),
  review({
    id: 'R-00515',
    postedOn: '2026-11-05',
    market: 'KR',
    lang: 'ko',
    appVersion: '3.0.0',
    rating: 3,
    body: '재밌긴 한데 GP 모으기가 너무 힘들어요. 무과금으로는 뽑기를 거의 못 하니까 미션 보상을 조금만 늘려 주세요.',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: 'GP를 얻기 어렵다는 과금 관련 의견이라 이슈에 묶지 않았습니다.',
    urgencyReason: '보상에 대한 의견이라 급하지 않습니다.',
  }),
  review({
    id: 'R-00516',
    postedOn: '2026-11-14',
    market: 'KR',
    lang: 'ko',
    appVersion: '3.0.0',
    rating: 4,
    body: '위시 리스트에 넣은 아이템이 많아지니까 찾기가 힘들어요. 넣은 순서나 종류별로 정렬하는 기능이 있으면 좋겠습니다.',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '위시 리스트 정렬 기능을 넣어 달라는 요청이라 버그로 보지 않았습니다.',
    urgencyReason: '정렬 기능 요청이라 급하지 않습니다.',
  }),
  inquiry({
    id: 'Q-023',
    postedOn: '2026-11-10',
    lang: 'ko',
    body: '다른 유저와 아이템을 교환하고 싶은데 어디서 신청하나요? 처음이라 방법을 잘 모르겠어요.',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'NORMAL',
    reason: '교환 방법을 묻는 단순 문의라 버그 이슈에 묶지 않았습니다.',
    urgencyReason: '사용 방법 문의라 안내가 필요하지만 급하지는 않습니다.',
  }),
  inquiry({
    id: 'Q-024',
    postedOn: '2026-11-12',
    lang: 'ja',
    body: 'GPに有効期限はありますか？しばらくログインできない期間があるので心配です。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: 'GP 유효기간을 묻는 문의라 고장 증상이 없어 유형만 기록했습니다.',
    urgencyReason: '규정 확인 문의라 급하지 않습니다.',
  }),
  inquiry({
    id: 'Q-025',
    postedOn: '2026-11-18',
    lang: 'ko',
    body: '예전에 끝난 가챠를 복각할 계획이 있나요? 그때 못 뽑은 옷이 있어서요.',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '지난 가챠를 다시 열어 달라는 요청이라 버그 제보가 아닙니다.',
    urgencyReason: '요청 글이라 급하지 않습니다.',
  }),
  inquiry({
    id: 'Q-026',
    postedOn: '2026-11-20',
    lang: 'ja',
    body: 'いつも楽しく遊んでいます。リヴリーにも頭以外にアクセサリーを着けられるようにしてもらえたらうれしいです。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '꾸미기 기능을 넓혀 달라는 요청이라 이슈에 묶을 증상이 없습니다.',
    urgencyReason: '꾸미기 범위에 대한 요청이라 급하지 않습니다.',
  }),
  inquiry({
    id: 'Q-027',
    postedOn: '2026-11-22',
    lang: 'ko',
    body: '게시판에서 어떤 유저가 계속 다른 사람 글에 비꼬는 댓글을 달아요. 신고는 어떻게 하나요?',
    result: 'NOT_GROUPED',
    typeLabel: 'REPORT',
    urgency: 'NORMAL',
    reason: '다른 유저의 매너를 알리고 신고 방법을 묻는 글이라 버그로 묶지 않았습니다.',
    urgencyReason: '유저 사이의 불편 신고라 안내가 필요하지만 급하지는 않습니다.',
  }),
  inquiry({
    id: 'Q-028',
    postedOn: '2026-11-27',
    lang: 'ja',
    body: '月額会員の特典がもう少し分かりやすいとうれしいです。値段に見合う内容なのか迷っています。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '유료 상품의 가격과 내용에 대한 의견이라 버그 증상이 없습니다.',
    urgencyReason: '가격 의견이라 급하지 않습니다.',
  }),
  inquiry({
    id: 'Q-029',
    postedOn: '2026-11-29',
    lang: 'ko',
    body: '변신약은 어떻게 만드나요? 필요한 열매를 어디서 구하는지 모르겠어요.',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '변신약 만드는 법을 묻는 초보 문의라 버그 이슈에 묶지 않았습니다.',
    urgencyReason: '사용 방법 문의라 급하지 않습니다.',
  }),

  // Claude로 처리하지 않은 리뷰(분모에만 들어감)
  review({
    id: 'R-00501',
    postedOn: '2026-11-20',
    appVersion: '3.1.0',
    rating: 5,
    body: 'いつも楽しく遊んでいます。',
  }),

  // 재생 대기 글. 값은 재생했을 때의 결과다
  inquiry({
    ...ISS001_JUDGMENT,
    id: 'Q-021',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ko',
    body: 'GLL 들어가면 튕겨요. 유료 구역에 들어가자마자 오류 창이 뜨고 타이틀 화면으로 돌아갑니다.',
    reason:
      '유료 구역(GLL)에 들어가면 타이틀로 돌아간다는 증상과 단계가 일본어 리뷰가 묶인 이 이슈와 같습니다. 언어는 달라도 같은 문제로 보고 붙였습니다.',
    infoChecks: {
      DEVICE: 'MISSING',
      OS_VERSION: 'MISSING',
      APP_VERSION: 'MISSING',
      REPRO_STEPS: 'CONFIRMED',
    },
  }),
  inquiry({
    ...ISS002_JUDGMENT,
    id: 'Q-022',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ko',
    body: '시간 갱신 실패라고 뜨고 홈 화면으로 넘어가지 않아요. 앱을 다시 켜도 같습니다.',
    reason:
      '앱을 켠 뒤 시간 갱신에서 넘어가지 않는다는 증상이 이 이슈의 글들과 같아 붙였습니다.',
    infoChecks: { DEVICE: 'MISSING' },
  }),

  // 수집함에 더 모아 둔 재생 대기 글(Q-030~Q-045). 모두 가상 문의다.
  // 대기 글은 데모 기준일(12-04)에 들어온 글인데, 그날이 든 3.2.0 후 기간의 JP·KR 분모(MARKET_WINDOWS.total)가
  // 이미 가득 차 있어 REVIEW를 더하면 분모를 넘는다. 그래서 리뷰는 더하지 않았다.
  // 결과가 고르게 섞이게 했다: 기존 이슈(ISS-003~ISS-009)에 하나씩 붙는 글 7건, 보류 4건, 묶지 않는 글 5건.
  // ISS-001·ISS-002에는 붙이지 않는다(이슈 요약은 마지막에 재생한 글의 summaryAfter가 이기므로 Q-021·Q-022와 겹치지 않게).
  inquiry({
    ...ISS004_JUDGMENT,
    id: 'Q-030',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ja',
    body: '模様替えで島の右端のアイテムを大きいものに替えてから、リヴリーが島の外へ歩いていって戻ってきません。タップしても反応がなく、お世話ができません。iPhone 12、iOS 26.1、アプリは3.2.0です。',
    reason:
      '꾸미기로 섬 끝 아이템을 바꾼 뒤 리블리가 섬 밖으로 나가 돌아오지 않는다는 증상과 장면이 이 이슈의 글들과 같아 붙였습니다.',
    summary: {
      ko: '꾸미기로 섬 오른쪽 끝 아이템을 바꾼 뒤 리블리가 섬 밖으로 나가 돌아오지 않는다는 문의입니다.',
      ja: '模様替えで島の右端のアイテムを替えたあと、リヴリーが島の外へ出て戻らないという問い合わせです。',
      en: 'Says that after swapping an item at the right edge of the island, the Livly walks off the island and does not come back.',
    },
    infoChecks: inquiryChecks('CONFIRMED', 'CONFIRMED', 'CONFIRMED', 'CONFIRMED'),
  }),
  inquiry({
    id: 'Q-031',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ja',
    body: 'いつも癒やされています。毎日の水やりと散歩が楽しみです。これからもリヴリーたちをよろしくお願いします。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '게임이 즐겁다는 칭찬 문의라 버그 증상이 없어 유형만 기록했습니다.',
    urgencyReason: '칭찬이라 따로 대응할 일이 없습니다.',
    summary: {
      ko: '물주기와 산책이 즐겁다는 칭찬 문의입니다.',
      ja: '水やりと散歩が楽しいという感謝の問い合わせです。',
      en: 'A thank-you message saying that watering and walks are fun.',
    },
  }),
  inquiry({
    id: 'Q-032',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ko',
    body: '요즘 게임이 자꾸 이상하게 돌아가요. 빨리 고쳐 주세요.',
    result: 'HOLD',
    holdReason: 'SYMPTOM_UNKNOWN',
    typeLabel: 'BUG',
    urgency: 'NORMAL',
    urgencyReason: '불편을 적었지만 무엇이 안 되는지는 알 수 없습니다.',
    summary: {
      ko: '게임이 이상하게 돌아가니 고쳐 달라는 문의입니다. 무엇이 안 되는지는 적혀 있지 않습니다.',
      ja: 'ゲームの動きがおかしいので直してほしいという問い合わせです。何ができないのかは書かれていません。',
      en: 'Says the game has been acting strangely and asks for a fix, without saying what is not working.',
    },
  }),
  inquiry({
    ...ISS003_JUDGMENT,
    id: 'Q-033',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ko',
    body: '가챠를 10연으로 돌리면 결과 화면에서 멈춰서 아무것도 안 눌려요. 갤럭시 S24, 안드로이드 16이고 앱은 3.2.0입니다. 10연 버튼을 누르고 연출이 끝나면 바로 멈춥니다.',
    reason: '가챠 결과 화면에서 멈춘다는 증상과 단계가 이 이슈의 리뷰들과 같아 붙였습니다.',
    infoChecks: inquiryChecks('CONFIRMED', 'CONFIRMED', 'CONFIRMED', 'CONFIRMED'),
  }),
  inquiry({
    id: 'Q-034',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ko',
    body: 'GP 가격이 너무 비싼 것 같아요. 옷 하나 사려면 몇 번을 결제해야 해서 부담됩니다.',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: 'GP 가격이 비싸다는 과금 의견이라 고장 난 기능이 없어 이슈에 묶지 않았습니다.',
    urgencyReason: '가격에 대한 의견이라 급하지 않습니다.',
    summary: {
      ko: 'GP 가격이 비싸 옷 하나 사기도 부담된다는 문의입니다.',
      ja: 'GPの値段が高く、服一つ買うのも負担だという問い合わせです。',
      en: 'Says GP is too expensive and buying even one outfit is a burden.',
    },
  }),
  inquiry({
    ...ISS005_JUDGMENT,
    id: 'Q-035',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ja',
    body: 'フレンドの島へ水やりのお返しに行こうとすると、読み込みの画面のまま進まなくなります。アプリを終了すれば戻れますが、お返しの途中からやり直しです。',
    reason:
      '물주기 답례로 친구 아일랜드에 갈 때 로딩에서 멈춘다는 증상과 단계가 이 이슈의 글들과 같아 붙였습니다.',
    infoChecks: inquiryChecks('MISSING', 'MISSING', 'MISSING', 'CONFIRMED'),
  }),
  inquiry({
    id: 'Q-036',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ja',
    body: '持ち物に入れていたアイテムがいくつか消えています。いつ消えたのか、どの画面で起きたのかは分かりません。',
    result: 'HOLD',
    holdReason: 'STAGE_UNKNOWN',
    typeLabel: 'BUG',
    symptomKo: '소지품의 아이템 몇 개가 사라짐',
    reason: '증상은 적혀 있지만 어느 단계에서 생기는지 읽을 수 없어 보류했습니다.',
    urgency: 'HIGH',
    urgencyReason: '갖고 있던 아이템이 사라졌다는 내용입니다.',
    summary: {
      ko: '소지품에 있던 아이템 몇 개가 사라졌다는 문의입니다. 언제, 어느 화면에서 사라졌는지는 모른다고 합니다.',
      ja: '持ち物にあったアイテムがいくつか消えたという問い合わせです。いつ、どの画面で消えたかは分からないとのことです。',
      en: 'Says several items in the inventory disappeared, and the user does not know when or on which screen.',
    },
  }),
  inquiry({
    ...ISS006_JUDGMENT,
    id: 'Q-037',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ko',
    body: '어젯밤에 스텝업 GP 세일 3단계를 결제했는데 GP가 들어오지 않았어요. 앱스토어 구매 내역에는 12월 3일 밤 11시 10분쯤 결제된 걸로 나옵니다.',
    reason:
      'GP 결제 뒤 GP가 들어오지 않았다는 증상과 단계가 이 이슈의 글들과 같아 붙였습니다.',
    infoChecks: inquiryChecks('MISSING', 'MISSING', 'MISSING', 'CONFIRMED'),
  }),
  inquiry({
    id: 'Q-038',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ja',
    body: 'ホムの着せ替えを保存できる枠をもう少し増やしてほしいです。季節ごとに着せ替えを変えたいので。',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'LOW',
    reason: '옷 갈아입기 저장 칸을 늘려 달라는 기능 요청이라 버그로 보지 않았습니다.',
    urgencyReason: '편의 기능 요청이라 급하지 않습니다.',
    summary: {
      ko: '홈의 옷 갈아입기 저장 칸을 늘려 달라는 요청입니다.',
      ja: 'ホムの着せ替えを保存する枠を増やしてほしいという要望です。',
      en: 'Asks for more slots to save outfits for the Hom.',
    },
  }),
  inquiry({
    ...ISS007_JUDGMENT,
    id: 'Q-039',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ja',
    body: '散歩を始めてしばらくすると「システムエラーが発生しました」と出てアプリが終了します。拾った木の実も消えてしまいました。',
    reason: '산책 도중 시스템 오류가 뜨고 앱이 꺼진다는 증상과 단계가 이 이슈의 글들과 같아 붙였습니다.',
    infoChecks: inquiryChecks('MISSING', 'MISSING', 'MISSING', 'CONFIRMED'),
  }),
  inquiry({
    id: 'Q-040',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ko',
    body: '가끔 화면 글자가 깨져서 네모로 나와요. 어느 화면이었는지는 기억이 안 나요.',
    result: 'HOLD',
    holdReason: 'STAGE_UNKNOWN',
    typeLabel: 'BUG',
    symptomKo: '화면의 글자가 깨져 네모로 보임',
    reason: '증상은 적혀 있지만 어느 화면에서 생기는지 읽을 수 없어 보류했습니다.',
    urgency: 'NORMAL',
    urgencyReason: '글자를 읽기 어렵지만 게임은 계속할 수 있습니다.',
    summary: {
      ko: '가끔 화면 글자가 깨져 네모로 보인다는 문의입니다. 어느 화면인지는 기억나지 않는다고 합니다.',
      ja: 'ときどき画面の文字が化けて四角で表示されるという問い合わせです。どの画面かは覚えていないとのことです。',
      en: 'Says text on screen sometimes shows up as boxes, and the user does not remember on which screen.',
    },
  }),
  inquiry({
    ...ISS008_JUDGMENT,
    id: 'Q-041',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ko',
    body: '다른 앱 알림을 보고 돌아오면 화면이 아래로 내려가서 아래쪽 버튼이 안 눌려요. 갤럭시 A35, 안드로이드 15이고 내비게이션은 3버튼입니다.',
    reason:
      '다른 앱에서 돌아오면 화면이 아래로 밀려 아래쪽 버튼을 누를 수 없다는 증상이 이 이슈의 글들과 같아 붙였습니다.',
    infoChecks: inquiryChecks('CONFIRMED', 'CONFIRMED', 'MISSING', 'CONFIRMED'),
  }),
  inquiry({
    id: 'Q-042',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ko',
    body: '이번 이벤트 보상은 언제 받을 수 있나요? 공지에서 찾지 못했어요.',
    result: 'NOT_GROUPED',
    typeLabel: 'OTHER',
    urgency: 'NORMAL',
    reason: '이벤트 보상을 받는 때를 묻는 문의라 버그 증상이 없어 유형만 기록했습니다.',
    urgencyReason: '이벤트 일정 문의라 안내가 필요하지만 급하지는 않습니다.',
    summary: {
      ko: '이번 이벤트 보상을 언제 받는지 묻는 문의입니다.',
      ja: '今回のイベント報酬をいつ受け取れるのかという問い合わせです。',
      en: 'Asks when the current event rewards will be given.',
    },
  }),
  inquiry({
    ...ISS009_JUDGMENT,
    id: 'Q-043',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ja',
    body: '忘れ去られたサロンに入ると、BGMが止まって何も聞こえなくなります。ほかの場所に移動するとまた流れます。',
    reason: '같은 장소에서 배경 음악만 나오지 않는다는 증상이 이 이슈의 글들과 같아 붙였습니다.',
    infoChecks: inquiryChecks('MISSING', 'MISSING', 'MISSING', 'CONFIRMED'),
  }),
  inquiry({
    id: 'Q-044',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ja',
    body: '昨日からなんだか動きが変です。確認してもらえますか。',
    result: 'HOLD',
    holdReason: 'SYMPTOM_UNKNOWN',
    typeLabel: 'BUG',
    urgency: 'NORMAL',
    urgencyReason: '무엇이 이상한지 적혀 있지 않아 영향을 알 수 없습니다.',
    summary: {
      ko: '어제부터 움직임이 이상하니 확인해 달라는 문의입니다. 무엇이 이상한지는 적혀 있지 않습니다.',
      ja: '昨日から動きがおかしいので確認してほしいという問い合わせです。何がおかしいのかは書かれていません。',
      en: 'Says something has felt off since yesterday and asks for a check, without saying what.',
    },
  }),
  inquiry({
    id: 'Q-045',
    seedRole: 'PENDING',
    postedOn: '2026-12-04',
    lang: 'ko',
    body: '휴대폰을 바꿨더니 예전 계정으로 들어갈 수가 없어요. 몇 년 동안 키운 리블리가 다 사라질까 봐 걱정입니다.',
    result: 'NOT_GROUPED',
    typeLabel: 'ACCOUNT',
    urgency: 'HIGH',
    reason: '기기를 바꾼 뒤 계정에 들어갈 수 없다는 계정 문의라 버그 이슈에 묶지 않았습니다.',
    urgencyReason: '계정을 쓸 수 없다는 내용입니다.',
    summary: {
      ko: '휴대폰을 바꾼 뒤 예전 계정으로 들어갈 수 없다는 문의입니다.',
      ja: 'スマホを替えたあと、以前のアカウントに入れなくなったという問い合わせです。',
      en: 'Says the user cannot get into their old account after switching phones.',
    },
  }),
]

/* ------------------------------------------------------------------ */
/* 재생 대기 글의 저장된 과정 (1.6)                                       */
/* ------------------------------------------------------------------ */

export interface PendingReplay {
  postId: string
  runId: string
  /** 재생 뒤 그 이슈의 요약(4.2: 재생으로 글이 붙으면 재생본의 요약으로 바뀜) */
  summaryAfter: string
  steps: StepCompleted[]
}

function postSteps(
  type: string,
  candidates: string,
  grouping: string,
  issueUpdate: string,
  impact: string,
): StepCompleted[] {
  return [
    { seq: 1, step: 'TYPE', label: '유형 판단', status: 'DONE', summary: type },
    { seq: 2, step: 'CANDIDATES', label: '후보 검색', status: 'DONE', summary: candidates },
    { seq: 3, step: 'GROUPING', label: '묶기 판단', status: 'DONE', summary: grouping },
    { seq: 4, step: 'ISSUE_UPDATE', label: '이슈 갱신', status: 'DONE', summary: issueUpdate },
    { seq: 5, step: 'IMPACT', label: '영향 판단', status: 'DONE', summary: impact },
  ]
}

/** 글 재생의 다섯 단계 코드와 이름. 순서가 단계 순서다 */
const POST_STEP_DEFS = [
  { step: 'TYPE', label: '유형 판단' },
  { step: 'CANDIDATES', label: '후보 검색' },
  { step: 'GROUPING', label: '묶기 판단' },
  { step: 'ISSUE_UPDATE', label: '이슈 갱신' },
  { step: 'IMPACT', label: '영향 판단' },
] as const

/**
 * 1단계(묶지 않음, 증상 불명 보류)나 3단계(발생 단계 불명 보류)에서 끝난 글의 단계.
 * 끝난 단계까지는 DONE, 남은 단계는 SKIPPED(요약 없음)다 (기능명세서 3.1)
 */
function stoppedPostSteps(...done: string[]): StepCompleted[] {
  return POST_STEP_DEFS.map((def, index) => ({
    seq: index + 1,
    step: def.step,
    label: def.label,
    status: index < done.length ? 'DONE' : 'SKIPPED',
    summary: done[index] ?? '',
  }))
}

/** 기존 이슈에 붙은 글의 재생 결과. 재생 뒤 이슈 요약은 원래 요약 끝에 한 문장을 덧붙인 것이다 */
function attachedReplay(
  postId: string,
  issueSummary: string,
  addedSentence: string,
  steps: StepCompleted[],
): PendingReplay {
  return {
    postId,
    runId: `RUN-post-${postId}`,
    summaryAfter: `${issueSummary} ${addedSentence}`,
    steps,
  }
}

/** 이슈에 붙지 않은 글(보류, 묶지 않음)의 재생 결과. 바뀌는 이슈 요약이 없다 */
function unattachedReplay(postId: string, steps: StepCompleted[]): PendingReplay {
  return { postId, runId: `RUN-post-${postId}`, summaryAfter: '', steps }
}

/** 시연 SC-2의 두 글. 나머지 대기 글의 과정은 이슈 정의(ISSUES) 뒤의 PENDING_REPLAYS에 더한다 */
const SC2_REPLAYS: readonly PendingReplay[] = [
  {
    postId: 'Q-021',
    runId: 'RUN-post-Q-021',
    summaryAfter:
      '유료 구역(GLL)에 들어가면 오류가 나고 타이틀 화면으로 돌아간다는 제보가 3.1.0 출시 다음 날(11-18)부터 일본 리뷰에서 늘었습니다. 맵에서 GLL을 고른 직후라는 글이 2건(R-00437, Q-007), 입구 다음 방까지 갔다가 돌아갔다는 글이 1건(R-00468) 있고, 무료 체험으로 처음 들어가 보려던 유저와 이미 결제한 유저 모두 같은 증상을 적었습니다. 3.1.1, 3.2.0으로 올린 뒤에도 고쳐지지 않았다는 리뷰가 있고, 한국어·일본어 가상 문의도 같은 증상을 적었습니다. 새로 들어온 한국어 가상 문의 1건(Q-021)도 같은 증상이라 이 이슈에 붙었습니다.',
    steps: postSteps(
      '버그 증상 있음: 유료 구역에 들어가면 오류가 나고 타이틀로 돌아감 · 긴급 높음',
      "후보 이슈 3개 (비슷한 글에서: '타이틀 복귀 오류')",
      "'타이틀 복귀 오류'에 붙임",
      '가상 문의 2건 → 3건',
      'JP 판정 그대로: 증가',
    ),
  },
  {
    postId: 'Q-022',
    runId: 'RUN-post-Q-022',
    summaryAfter:
      '3.0.0 출시 뒤 앱을 켜면 로고 다음 화면에서 「時間の更新に失敗しました」 메시지가 뜨고 넘어가지 않는다는 제보가 일본 리뷰에 이어집니다. 몇 번 다시 시도하거나 앱을 다시 켜면 들어갈 수 있다는 글이 2건(R-00301, R-00322) 있지만, 매일 아침이나 매번 생긴다는 글도 있습니다. 기기가 적힌 제보는 AQUOS sense8 1건뿐입니다. 새로 들어온 한국어 가상 문의 1건(Q-022)은 앱을 다시 켜도 같다고 적었고, 같은 증상이라 이 이슈에 붙었습니다.',
    steps: postSteps(
      '버그 증상 있음: 시간 갱신 실패 메시지가 뜨고 화면이 넘어가지 않음 · 긴급 보통',
      "후보 이슈 3개 (비슷한 글에서: '시간 갱신 실패')",
      "'시간 갱신 실패'에 붙임",
      '가상 문의 1건 → 2건',
      'JP 판정 그대로: 비교 불가(처리 범위 밖)',
    ),
  },
]

/* ------------------------------------------------------------------ */
/* 이슈와 초안                                                           */
/* ------------------------------------------------------------------ */

export interface FixtureIssue {
  id: string
  packageId: string
  title: string
  typeLabel: TypeLabel
  summary: string
  relatedChangeItem: RelatedChangeItem | null
  reason: string
  actions: IssueAction[]
  ticketDraftId: string
  questionDraftId: string | null
}

function clauseRef(clauseId: string) {
  const clause = CLAUSES.find((item) => item.id === clauseId)
  if (!clause) throw new Error(`없는 조항: ${clauseId}`)
  return {
    id: clause.id,
    number: clause.number,
    title: clause.title,
    synthetic: clause.synthetic,
  }
}

export const ISSUES: readonly FixtureIssue[] = [
  {
    id: 'ISS-001',
    packageId: PACKAGE_ID,
    title: '타이틀 복귀 오류',
    typeLabel: 'BUG',
    summary:
      '유료 구역(GLL)에 들어가면 오류가 나고 타이틀 화면으로 돌아간다는 제보가 3.1.0 출시 다음 날(11-18)부터 일본 리뷰에서 늘었습니다. 맵에서 GLL을 고른 직후라는 글이 2건(R-00437, Q-007), 입구 다음 방까지 갔다가 돌아갔다는 글이 1건(R-00468) 있고, 무료 체험으로 처음 들어가 보려던 유저와 이미 결제한 유저 모두 같은 증상을 적었습니다. 3.1.1, 3.2.0으로 올린 뒤에도 고쳐지지 않았다는 리뷰가 있고, 한국어·일본어 가상 문의도 같은 증상을 적었습니다.',
    relatedChangeItem: {
      id: 'CHG-livly-3.1.0-01',
      kind: 'EVENT',
      title: 'GLL 무료 체험 이벤트 시작',
      synthetic: true,
    },
    reason:
      '3.1.0의 GLL 무료 체험 이벤트로 유료 구역에 처음 들어가는 유저가 한꺼번에 늘었을 가능성이 있습니다. 같은 시기에 유료 구역 진입 오류 제보가 0건에서 10건으로 늘어 관련 가능성 항목으로 표시합니다.',
    actions: [
      {
        kind: 'QUESTION',
        text: '기기 정보가 없는 제보의 제보자에게 기기 모델명과 OS 버전을 묻습니다. 리뷰는 답글로, 문의는 문의 회신으로 묻습니다.',
        clause: clauseRef('bug-report#M-01'),
        owner: '운영팀',
        due: '12-05까지',
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '유료 구역 진입 재현 절차(맵에서 GLL 선택, 입구 다음 방으로 이동)를 정리해 개발팀에 티켓으로 전달합니다. 같은 증상 제보가 전달 기준(5건 이상)을 넘었습니다.',
        clause: clauseRef('bug-report#M-05'),
        owner: '개발팀',
        due: '같은 증상 제보 5건 이상일 때',
        done: false,
      },
      {
        kind: 'NEXT_STEP',
        text: 'GLL 무료 체험 이벤트 기간에 결제하고도 들어가지 못한 유저가 있는지 결제 기록 확인을 요청합니다.',
        clause: clauseRef('bug-report#M-06'),
        owner: null,
        due: null,
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '다음 유료 구역 이벤트(3.3.0) 전에 이번에 문제가 된 진입 경로 두 곳을 실제 기기로 점검하도록 준비 카드에 넣습니다.',
        clause: clauseRef('bug-report#M-07'),
        owner: '운영팀',
        due: '12-09까지',
        done: false,
      },
    ],
    ticketDraftId: 'DRF-ISS-001-TICKET',
    questionDraftId: 'DRF-ISS-001-QUESTION',
  },
  {
    id: 'ISS-002',
    packageId: PACKAGE_ID,
    title: '시간 갱신 실패',
    typeLabel: 'BUG',
    summary:
      '3.0.0 출시 뒤 앱을 켜면 로고 다음 화면에서 「時間の更新に失敗しました」 메시지가 뜨고 넘어가지 않는다는 제보가 일본 리뷰에 이어집니다. 몇 번 다시 시도하거나 앱을 다시 켜면 들어갈 수 있다는 글이 2건(R-00301, R-00322) 있지만, 매일 아침이나 매번 생긴다는 글도 있습니다. 기기가 적힌 제보는 AQUOS sense8 1건뿐입니다.',
    relatedChangeItem: {
      id: 'CHG-livly-3.0.0-02',
      kind: 'FEATURE',
      title: '시간 동기화 방식 변경',
      synthetic: true,
    },
    reason:
      '3.0.0에서 시간 동기화 방식을 바꾼 것과 관련이 있을 가능성이 있습니다. 다만 전 기간이 처리 범위 밖이라 전후를 비교할 수 없습니다.',
    actions: [
      {
        kind: 'QUESTION',
        text: '기기 정보가 없는 제보자에게 기기 모델명, OS 버전, 통신 환경(Wi-Fi 또는 모바일 데이터)을 묻습니다.',
        clause: clauseRef('bug-report#M-01'),
        owner: '운영팀',
        due: null,
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '시간 갱신 실패가 나는 기기와 통신 환경을 표로 정리해 개발팀에 전달합니다.',
        clause: clauseRef('bug-report#M-05'),
        owner: null,
        due: null,
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '"앱을 다시 켜면 넘어간다"는 안내를 답변에 써도 되는지 개발팀에 확인받고, 확인되면 같은 문장으로 안내합니다.',
        clause: clauseRef('bug-report#M-11'),
        owner: '운영팀',
        due: '개발팀 확인 뒤',
        done: false,
      },
    ],
    ticketDraftId: 'DRF-ISS-002-TICKET',
    questionDraftId: 'DRF-ISS-002-QUESTION',
  },
  {
    id: 'ISS-003',
    packageId: PACKAGE_ID,
    title: '가챠 결과 화면 멈춤',
    typeLabel: 'BUG',
    summary:
      '가챠를 1회나 10연으로 돌리면 결과 화면에서 멈추고 아무것도 누를 수 없다는 제보가 일본 리뷰 2건, 한국 리뷰 1건 있습니다. 세 건 모두 앱 버전이 3.2.0이고 기기와 OS가 적혀 있습니다(iPhone 13, Pixel 8, 갤럭시 S22).',
    relatedChangeItem: null,
    reason:
      '비교할 수 있는 기간이 부족해 관련 가능성 항목을 고르지 않았습니다.',
    actions: [
      {
        kind: 'NEXT_STEP',
        text: '수집 기간이 채워지면 전후 건수를 다시 확인합니다.',
        clause: clauseRef('bug-report#M-05'),
        owner: null,
        due: null,
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '멈춘 화면과 그 화면에 머문 시간을 기록하고, 뽑은 아이템이 소지품에 들어왔는지 제보자에게 확인합니다. 들어오지 않았다면 사용한 GP와 뽑은 시각을 받아 개발팀에 지급 기록 확인을 요청합니다.',
        clause: clauseRef('bug-report#M-09'),
        owner: '운영팀',
        due: '12-06까지',
        done: false,
      },
    ],
    ticketDraftId: 'DRF-ISS-003-TICKET',
    questionDraftId: null,
  },
  {
    id: 'ISS-004',
    packageId: PACKAGE_ID,
    title: '리블리가 섬 가장자리 밖으로 나가 돌아오지 않음',
    typeLabel: 'BUG',
    summary:
      '3.1.0 출시 다음 날(11-18)부터 자기 아일랜드에서 리블리가 섬 가장자리를 넘어 화면 밖으로 걸어 나가 돌아오지 않는다는 제보가 이어집니다. 꾸미기(模様替え)로 섬 끝 자리의 아이템을 바꾸고 저장한 뒤 생겼다는 글이 4건(R-00426, R-00453, R-00469, Q-006) 있고, 밖에 나간 리블리는 눌러도 반응하지 않아 돌보기를 할 수 없습니다. 앱을 다시 켜면 제자리로 돌아오지만 몇 분 뒤 다시 나간다고 합니다. 문의 1건(Q-008)은 홈(아바타)도 섬 바깥 자리에 서 있다고 적었습니다.',
    relatedChangeItem: {
      id: 'CHG-livly-3.1.0-02',
      kind: 'FEATURE',
      title: '아일랜드 걷기 범위 확장',
      synthetic: true,
    },
    reason:
      '3.1.0의 아일랜드 걷기 범위 확장으로 리블리가 섬 끝 아이템 뒤까지 걸어갈 수 있게 된 것과 관련이 있을 가능성이 있습니다. 3.1.0 전 기간에는 같은 제보가 없었습니다.',
    actions: [
      {
        kind: 'QUESTION',
        text: '기기 정보가 없는 제보자에게 기기 모델명과 OS 버전, 문제가 생기기 전에 꾸미기로 아이템을 바꿨는지 묻습니다.',
        clause: clauseRef('bug-report#M-04'),
        owner: '운영팀',
        due: '12-05까지',
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '재현 순서가 적힌 제보 3건(R-00426, R-00469, Q-006)을 바탕으로 티켓을 전달합니다. 같은 증상 제보가 9건이라 전달 기준을 넘었습니다.',
        clause: clauseRef('bug-report#M-05'),
        owner: '개발팀',
        due: '12-05까지',
        done: false,
      },
      {
        kind: 'NEXT_STEP',
        text: '"앱을 완전히 닫았다가 다시 열면 제자리로 돌아온다"는 임시 방법을 개발팀이 확인하면 제보자 모두에게 같은 문장으로 안내합니다.',
        clause: clauseRef('bug-report#M-11'),
        owner: '운영팀',
        due: '개발팀 확인 뒤',
        done: null,
      },
    ],
    ticketDraftId: 'DRF-ISS-004-TICKET',
    questionDraftId: 'DRF-ISS-004-QUESTION',
  },
  {
    id: 'ISS-005',
    packageId: PACKAGE_ID,
    title: '물주기 답례로 친구 섬에 갈 때 로딩에서 멈춤',
    typeLabel: 'BUG',
    summary:
      '물주기 답례 상대를 누르거나 친구 아일랜드로 이동하면 로딩 화면에서 넘어가지 않는다는 제보입니다. 3.0.0 때(11-08)부터 있었고 3.1.0 뒤에도 비슷한 빈도로 이어집니다. 앱을 강제로 닫으면 다시 쓸 수 있지만 하던 물주기를 처음부터 다시 해야 하고, 모든 상대에서 생기지는 않는다는 글이 있습니다.',
    relatedChangeItem: null,
    reason:
      '3.1.0 전후의 비율 차이가 기준(10%p)에 못 미치고 업데이트 전부터 같은 제보가 있어, 이번 업데이트의 변경 항목과 연결하지 않았습니다.',
    actions: [
      {
        kind: 'QUESTION',
        text: '모든 친구에게서 생기는지, 특정 친구의 섬에서만 생기는지 제보자에게 묻습니다.',
        clause: clauseRef('bug-report#M-04'),
        owner: '운영팀',
        due: null,
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '멈추는 화면(답례 상대 선택 뒤 로딩), 기다린 시간, 통신 환경을 정리해 개발팀에 전달합니다.',
        clause: clauseRef('bug-report#M-09'),
        owner: '개발팀',
        due: '12-08까지',
        done: false,
      },
    ],
    ticketDraftId: 'DRF-ISS-005-TICKET',
    questionDraftId: 'DRF-ISS-005-QUESTION',
  },
  {
    id: 'ISS-006',
    packageId: PACKAGE_ID,
    title: 'GP 구매 뒤 결제는 됐는데 GP가 들어오지 않음',
    typeLabel: 'BUG',
    summary:
      '11-24부터 GP를 구매해 결제는 끝났는데 게임 안 GP가 늘지 않았다는 제보가 리뷰와 문의로 들어옵니다. 스텝업 GP 세일 2단계를 산 뒤라는 글과, 구매 중 통신 오류 창이 뜬 뒤라는 글이 있습니다. 문의 2건은 결제 수단과 시각을 적어 바로 결제 기록을 확인할 수 있습니다.',
    relatedChangeItem: {
      id: 'CHG-livly-3.1.1-01',
      kind: 'EVENT',
      title: '스텝업 GP 세일 시작',
      synthetic: true,
    },
    reason:
      '3.1.1에서 시작한 스텝업 GP 세일과 관련이 있을 가능성이 있습니다. 다만 후 기간이 수집 끝(12-03)을 넘어 전후 비교는 아직 할 수 없습니다.',
    actions: [
      {
        kind: 'NEXT_STEP',
        text: '결제 시각과 수단이 적힌 문의 2건(Q-013, Q-015)의 결제 기록 확인을 개발팀에 바로 요청합니다.',
        clause: clauseRef('bug-report#M-08'),
        owner: '운영팀',
        due: '12-04까지',
        done: false,
      },
      {
        kind: 'QUESTION',
        text: '리뷰 제보자 3명에게는 답글에서 결제 정보를 묻지 않고 문의 창구로 안내합니다.',
        clause: clauseRef('bug-report#M-08'),
        owner: '운영팀',
        due: '12-05까지',
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '스텝업 2단계 구매와 구매 중 통신 끊김 두 경우의 재현 절차를 티켓으로 전달합니다.',
        clause: clauseRef('bug-report#M-05'),
        owner: '개발팀',
        due: '같은 증상 제보 5건 이상일 때',
        done: false,
      },
    ],
    ticketDraftId: 'DRF-ISS-006-TICKET',
    questionDraftId: 'DRF-ISS-006-QUESTION',
  },
  {
    id: 'ISS-007',
    packageId: PACKAGE_ID,
    title: '산책 시작 10분쯤 뒤 앱이 꺼짐',
    typeLabel: 'BUG',
    summary:
      '3.0.0 출시 뒤 산책을 시작하고 10~15분쯤 지나면 시스템 오류가 뜨거나 앱이 꺼진다는 제보가 일본·한국 리뷰에 있습니다. 산책 중에 주운 것이 사라진다는 글이 있고, 5분씩 나눠 산책하면 생기지 않는다거나 기기가 뜨거울 때 잦다는 글도 있습니다.',
    relatedChangeItem: {
      id: 'CHG-livly-3.0.0-01',
      kind: 'FEATURE',
      title: '산책 중 만남 연출 추가',
      synthetic: true,
    },
    reason:
      '3.0.0에서 추가한 산책 중 만남 연출과 관련이 있을 가능성이 있습니다. 3.0.0의 전 기간이 처리 범위 밖이라 전후 비교는 할 수 없습니다.',
    actions: [
      {
        kind: 'NEXT_STEP',
        text: '꺼지기 직전 화면(산책 중), 산책을 시작하고 지난 시간, 기기 온도 이야기를 기기·OS별로 정리해 전달합니다.',
        clause: clauseRef('bug-report#M-09'),
        owner: '개발팀',
        due: '12-08까지',
        done: false,
      },
      {
        kind: 'QUESTION',
        text: '앱 버전이 없는 리뷰(R-00352)와 기기 정보가 없는 제보자에게 기기 모델명과 앱 버전을 묻습니다.',
        clause: clauseRef('bug-report#M-03'),
        owner: '운영팀',
        due: null,
        done: null,
      },
    ],
    ticketDraftId: 'DRF-ISS-007-TICKET',
    questionDraftId: 'DRF-ISS-007-QUESTION',
  },
  {
    id: 'ISS-008',
    packageId: PACKAGE_ID,
    title: '시작할 때 화면이 아래로 밀려 아래쪽 버튼이 안 눌림',
    typeLabel: 'BUG',
    summary:
      '11-25부터 앱을 켜거나 다른 앱에서 돌아오면 화면 전체가 아래로 밀려 아래쪽 메뉴와 확인 버튼이 잘린다는 제보가 이어집니다. 기기가 적힌 제보는 모두 Android이고 iOS 제보는 아직 없습니다. 앱을 완전히 닫고 다시 열면 돌아오고, 내비게이션을 3버튼으로 쓰는 기기에서 생겼다는 글과 제스처로 바꾸니 덜 생긴다는 글이 있습니다.',
    relatedChangeItem: {
      id: 'CHG-livly-3.1.1-02',
      kind: 'FEATURE',
      title: 'Android 화면 아래쪽 여백 조정',
      synthetic: true,
    },
    reason:
      '3.1.1의 Android 화면 아래쪽 여백 조정과 관련이 있을 가능성이 있습니다. 후 기간이 수집 끝(12-03)을 넘어 전후 비교는 아직 할 수 없습니다.',
    actions: [
      {
        kind: 'QUESTION',
        text: '제보자에게 내비게이션 방식(3버튼 또는 제스처)과 글자 크기 설정을 묻습니다.',
        clause: clauseRef('bug-report#M-10'),
        owner: '운영팀',
        due: '12-05까지',
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '확인된 기종(Pixel 9a, Galaxy A55, AQUOS wish4)과 설정을 기종별 표로 정리해 티켓에 붙입니다.',
        clause: clauseRef('bug-report#M-10'),
        owner: '개발팀',
        due: '12-06까지',
        done: false,
      },
      {
        kind: 'NEXT_STEP',
        text: '"앱을 완전히 닫고 다시 열기" 임시 방법을 개발팀이 확인하면 같은 문장으로 안내합니다.',
        clause: clauseRef('bug-report#M-11'),
        owner: null,
        due: null,
        done: null,
      },
    ],
    ticketDraftId: 'DRF-ISS-008-TICKET',
    questionDraftId: 'DRF-ISS-008-QUESTION',
  },
  {
    id: 'ISS-009',
    packageId: PACKAGE_ID,
    title: '일부 장소에서 배경 음악이 나오지 않음',
    typeLabel: 'BUG',
    summary:
      '「忘れ去られたサロン」 같은 일부 장소에 들어가면 배경 음악만 나오지 않는다는 제보입니다. 다른 장소로 나오면 다시 나오고, 소리 설정이나 음량은 켜 두었다는 글이 2건(R-00346, Q-002) 있습니다. 이어폰 연결과 관계가 있는지는 제보마다 다릅니다.',
    relatedChangeItem: null,
    reason:
      '3.0.0의 전 기간이 처리 범위 밖이라 전후를 비교할 수 없고, 소리와 관련된 변경 항목도 릴리스 노트에 없어 관련 가능성 항목을 고르지 않았습니다.',
    actions: [
      {
        kind: 'NEXT_STEP',
        text: '게임 진행에 지장이 없는 긴급 낮음 이슈라 다음 월요일(12-07) 묶음 전달에 넣습니다.',
        clause: clauseRef('bug-report#M-12'),
        owner: '운영팀',
        due: '12-07(월)',
        done: false,
      },
      {
        kind: 'QUESTION',
        text: '음악이 나오지 않는 장소 이름과 이어폰 연결 여부를 제보자에게 묻습니다.',
        clause: clauseRef('bug-report#M-04'),
        owner: '운영팀',
        due: null,
        done: null,
      },
    ],
    ticketDraftId: 'DRF-ISS-009-TICKET',
    questionDraftId: 'DRF-ISS-009-QUESTION',
  },
]

/* ------------------------------------------------------------------ */
/* 수집함에 더 모아 둔 대기 글의 저장된 과정 (1.6)                         */
/* ------------------------------------------------------------------ */

function fixedIssue(issueId: string): FixtureIssue {
  const issue = ISSUES.find((item) => item.id === issueId)
  if (!issue) throw new Error(`없는 이슈: ${issueId}`)
  return issue
}

function issueSummary(issueId: string): string {
  return fixedIssue(issueId).summary
}

/** 붙은 이슈의 후보 검색·묶기 판단 줄. 후보 수는 SC-2의 두 글과 같은 3개다 */
function candidateLine(title: string): string {
  return `후보 이슈 3개 (비슷한 글에서: '${title}')`
}

const NO_SIMILAR_CANDIDATES = "후보 이슈 3개 (비슷한 글에서: 없음)"
const HOLD_STAGE_UNKNOWN_LINE = '보류: 발생 단계를 읽을 수 없음'

const ISS003_TITLE = fixedIssue('ISS-003').title
const ISS004_TITLE = fixedIssue('ISS-004').title
const ISS005_TITLE = fixedIssue('ISS-005').title
const ISS006_TITLE = fixedIssue('ISS-006').title
const ISS007_TITLE = fixedIssue('ISS-007').title
const ISS008_TITLE = fixedIssue('ISS-008').title
const ISS009_TITLE = fixedIssue('ISS-009').title

/**
 * 재생 대기 글마다 저장된 과정. 글 순서(POSTS)와 같은 순서로 둔다.
 * 이슈 갱신 줄의 "n건 → n+1건"은 처음 상태의 가상 문의 건수 기준이다(다른 대기 글을 먼저 넣어도 같은 이슈에 붙는 글이 없어 그대로다)
 */
export const PENDING_REPLAYS: readonly PendingReplay[] = [
  ...SC2_REPLAYS,
  attachedReplay(
    'Q-030',
    issueSummary('ISS-004'),
    '새로 들어온 일본어 가상 문의 1건(Q-030)도 꾸미기로 섬 오른쪽 끝 아이템을 바꾼 뒤 같은 증상이 생겼다고 적어 이 이슈에 붙었습니다.',
    postSteps(
      '버그 증상 있음: 리블리가 섬 밖으로 걸어 나가 돌아오지 않고 눌러지지 않음 · 긴급 보통',
      candidateLine(ISS004_TITLE),
      `'${ISS004_TITLE}'에 붙임`,
      '가상 문의 3건 → 4건',
      'JP 판정 그대로: 증가',
    ),
  ),
  unattachedReplay(
    'Q-031',
    stoppedPostSteps('버그 증상 없음: 물주기와 산책이 즐겁다는 칭찬 · 긴급 낮음'),
  ),
  unattachedReplay(
    'Q-032',
    stoppedPostSteps('버그 증상 모름: 무엇이 안 되는지 적혀 있지 않음 · 긴급 보통'),
  ),
  attachedReplay(
    'Q-033',
    issueSummary('ISS-003'),
    '새로 들어온 한국어 가상 문의 1건(Q-033)도 10연을 돌린 뒤 결과 화면에서 멈춘다고 기기와 OS를 적어 보내 이 이슈에 붙었습니다.',
    postSteps(
      '버그 증상 있음: 가챠를 돌린 뒤 결과 화면에서 멈춤 · 긴급 보통',
      candidateLine(ISS003_TITLE),
      `'${ISS003_TITLE}'에 붙임`,
      '가상 문의 0건 → 1건',
      'JP 판정 그대로: 비교 불가(수집 기간 부족)',
    ),
  ),
  unattachedReplay(
    'Q-034',
    stoppedPostSteps('버그 증상 없음: GP 가격이 비싸다는 의견 · 긴급 낮음'),
  ),
  attachedReplay(
    'Q-035',
    issueSummary('ISS-005'),
    '새로 들어온 일본어 가상 문의 1건(Q-035)도 답례하러 친구 섬에 가는 로딩에서 멈춘다고 적어 이 이슈에 붙었습니다.',
    postSteps(
      '버그 증상 있음: 친구 아일랜드로 이동하면 로딩 화면에서 넘어가지 않음 · 긴급 보통',
      candidateLine(ISS005_TITLE),
      `'${ISS005_TITLE}'에 붙임`,
      '가상 문의 2건 → 3건',
      'JP 판정 그대로: 변화 없음',
    ),
  ),
  unattachedReplay(
    'Q-036',
    stoppedPostSteps(
      '버그 증상 있음: 소지품의 아이템 몇 개가 사라짐 · 긴급 높음',
      NO_SIMILAR_CANDIDATES,
      HOLD_STAGE_UNKNOWN_LINE,
    ),
  ),
  attachedReplay(
    'Q-037',
    issueSummary('ISS-006'),
    '새로 들어온 한국어 가상 문의 1건(Q-037)도 스텝업 GP 세일 3단계를 결제한 뒤 GP가 들어오지 않았다고 결제 시각을 적어 보내 이 이슈에 붙었습니다.',
    postSteps(
      '버그 증상 있음: GP를 구매해 결제는 끝났는데 게임 안 GP가 늘지 않음 · 긴급 높음',
      candidateLine(ISS006_TITLE),
      `'${ISS006_TITLE}'에 붙임`,
      '가상 문의 3건 → 4건',
      'JP 판정 그대로: 비교 불가(수집 기간 부족)',
    ),
  ),
  unattachedReplay(
    'Q-038',
    stoppedPostSteps('버그 증상 없음: 옷 갈아입기 저장 칸을 늘려 달라는 요청 · 긴급 낮음'),
  ),
  attachedReplay(
    'Q-039',
    issueSummary('ISS-007'),
    '새로 들어온 일본어 가상 문의 1건(Q-039)도 산책 도중 시스템 오류가 뜨고 앱이 꺼졌다고 적어 이 이슈에 붙었습니다.',
    postSteps(
      '버그 증상 있음: 산책을 시작하고 얼마 뒤 시스템 오류가 뜨고 앱이 꺼짐 · 긴급 보통',
      candidateLine(ISS007_TITLE),
      `'${ISS007_TITLE}'에 붙임`,
      '가상 문의 1건 → 2건',
      'JP 판정 그대로: 비교 불가(처리 범위 밖)',
    ),
  ),
  unattachedReplay(
    'Q-040',
    stoppedPostSteps(
      '버그 증상 있음: 화면의 글자가 깨져 네모로 보임 · 긴급 보통',
      NO_SIMILAR_CANDIDATES,
      HOLD_STAGE_UNKNOWN_LINE,
    ),
  ),
  attachedReplay(
    'Q-041',
    issueSummary('ISS-008'),
    '새로 들어온 한국어 가상 문의 1건(Q-041)도 다른 앱에서 돌아오면 화면이 아래로 밀린다고 적었습니다. 내비게이션을 3버튼으로 쓰는 Android 기기이고, 같은 증상이라 이 이슈에 붙었습니다.',
    postSteps(
      '버그 증상 있음: 다른 앱에서 돌아오면 화면이 아래로 밀려 아래쪽 버튼이 안 눌림 · 긴급 보통',
      candidateLine(ISS008_TITLE),
      `'${ISS008_TITLE}'에 붙임`,
      '가상 문의 2건 → 3건',
      'JP 판정 그대로: 비교 불가(수집 기간 부족)',
    ),
  ),
  unattachedReplay(
    'Q-042',
    stoppedPostSteps('버그 증상 없음: 이벤트 보상을 받는 때를 묻는 문의 · 긴급 보통'),
  ),
  attachedReplay(
    'Q-043',
    issueSummary('ISS-009'),
    '새로 들어온 일본어 가상 문의 1건(Q-043)도 「忘れ去られたサロン」에서만 배경 음악이 멈춘다고 적어 이 이슈에 붙었습니다.',
    postSteps(
      '버그 증상 있음: 특정 장소에 들어가면 배경 음악이 나오지 않음 · 긴급 낮음',
      candidateLine(ISS009_TITLE),
      `'${ISS009_TITLE}'에 붙임`,
      '가상 문의 2건 → 3건',
      'JP 판정 그대로: 비교 불가(처리 범위 밖)',
    ),
  ),
  unattachedReplay(
    'Q-044',
    stoppedPostSteps('버그 증상 모름: 무엇이 이상한지 적혀 있지 않음 · 긴급 보통'),
  ),
  unattachedReplay(
    'Q-045',
    stoppedPostSteps('버그 증상 없음: 기기를 바꾼 뒤 예전 계정에 들어갈 수 없다는 계정 문의 · 긴급 높음'),
  ),
]

export interface FixtureTicketDraft {
  id: string
  kind: 'TICKET'
  issueId: string
  editable: TicketEditable
  baseDateNote: string
  clauseIds: string[]
}

export interface FixtureQuestionDraft {
  id: string
  kind: 'QUESTION'
  issueId: string
  editable: QuestionEditable
  clauseIds: string[]
}

export type FixtureDraft = FixtureTicketDraft | FixtureQuestionDraft

export const DRAFTS: readonly FixtureDraft[] = [
  {
    id: 'DRF-ISS-001-TICKET',
    kind: 'TICKET',
    issueId: 'ISS-001',
    editable: {
      title: '[3.1.0] 유료 구역(GLL) 진입 시 오류 후 타이틀 화면으로 돌아감',
      symptom:
        '유료 구역(GLL)에 들어가면 오류 창이 뜨고 타이틀 화면으로 돌아갑니다. 맵에서 GLL을 고른 직후라는 제보와 입구 다음 방까지 갔다가 돌아갔다는 제보가 있습니다. 캐시 삭제와 재설치로도 고쳐지지 않았고, 3.1.1과 3.2.0에서도 같은 제보가 있습니다. 영향 범위: 3.1.0 출시 뒤 JP 리뷰 12건, 한국어·일본어 가상 문의에도 같은 제보가 있습니다(문의 건수는 이슈 상세의 채널별 건수 참고). 무료 체험 유저와 이미 결제한 유저 모두 해당합니다.',
      reproHints:
        '1) 3.1.0 이상에서 로그인 2) 섬 화면에서 맵을 열고 GLL 선택 3) 오류 창 뒤 타이틀 화면으로 돌아가는지 확인 4) 들어가진다면 입구 다음 방으로 이동해 같은 오류가 나는지 확인. 무료 체험 이벤트 대상 계정과 유료 회원 계정에서 각각 확인해 주세요. 기기가 확인된 제보는 Galaxy S23(Android 16), Pixel 7입니다.',
      severity: 'HIGH',
      severityReason:
        '돈을 내고 산 구역에 들어갈 수 없다는 제보가 후 기간에 10건 있고, 무료 체험 기간 안에 고치지 못하면 체험 뒤 결제로 이어지지 않습니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05', 'bug-report#M-06'],
  },
  {
    id: 'DRF-ISS-001-QUESTION',
    kind: 'QUESTION',
    issueId: 'ISS-001',
    editable: {
      body: '불편을 드려 죄송합니다. 유료 구역(GLL)에 들어갈 때 생기는 문제를 확인하고 있습니다. 확인을 위해 아래 내용을 알려 주세요. 1) 사용 중인 기기 모델명과 OS 버전 2) 앱 버전 3) 오류가 나기 직전에 하신 조작(맵에서 GLL을 고른 직후인지, 입구 다음 방으로 넘어갈 때인지) 4) 무료 체험으로 들어가셨는지, 결제 뒤 들어가셨는지',
    },
    clauseIds: [
      'bug-report#M-01',
      'bug-report#M-02',
      'bug-report#M-03',
      'bug-report#M-04',
    ],
  },
  {
    id: 'DRF-ISS-002-TICKET',
    kind: 'TICKET',
    issueId: 'ISS-002',
    editable: {
      title: '[3.0.0] 앱 시작 때 시간 갱신 실패로 넘어가지 않음',
      symptom:
        '앱을 켜면 로고 다음 화면에서 「時間の更新に失敗しました」 메시지가 뜨고 다음 화면으로 넘어가지 않습니다. 몇 번 다시 시도하거나 앱을 다시 켜면 들어갈 수 있다는 제보가 2건 있지만, 매일 아침이나 매번 생긴다는 제보도 있습니다. 영향 범위: JP 리뷰 6건(3.0.0 뒤 5건), 한국어 가상 문의에도 같은 제보가 있습니다(문의 건수는 이슈 상세의 채널별 건수 참고). 기기가 확인된 제보는 AQUOS sense8 1건입니다.',
      reproHints:
        '1) 3.0.0 이상에서 앱 시작 2) 로고 다음 화면에서 시간 갱신 메시지가 뜨는지 확인 3) 앱을 다시 켜도 같은지, 기기를 재시작하면 넘어가는지 확인 4) Wi-Fi와 모바일 데이터에서 각각 확인.',
      severity: 'MEDIUM',
      severityReason:
        '후 기간에 리뷰 5건이 있고, 다시 켜기 전까지는 앱에 들어갈 수 없는 증상입니다. 다시 켜면 들어갈 수 있다는 제보가 있어 높음이 아닌 중간으로 제안합니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05'],
  },
  {
    id: 'DRF-ISS-002-QUESTION',
    kind: 'QUESTION',
    issueId: 'ISS-002',
    editable: {
      body: '불편을 드려 죄송합니다. 확인을 위해 사용 중인 기기 모델명, OS 버전, 앱 버전, 메시지가 뜰 때의 통신 환경(Wi-Fi 또는 모바일 데이터)과 메시지가 뜨기 직전에 하신 조작을 알려 주세요.',
    },
    clauseIds: [
      'bug-report#M-01',
      'bug-report#M-02',
      'bug-report#M-03',
      'bug-report#M-04',
    ],
  },
  {
    id: 'DRF-ISS-003-TICKET',
    kind: 'TICKET',
    issueId: 'ISS-003',
    editable: {
      title: '[3.2.0] 가챠 결과 화면에서 멈춤',
      symptom:
        '가챠를 1회나 10연으로 돌린 뒤 결과 화면에서 멈추고 아무것도 누를 수 없습니다. 영향 범위: 3.2.0의 JP 리뷰 2건, KR 리뷰 1건. iOS(iPhone 13·iOS 26.1)와 Android(Pixel 8·Android 16, 갤럭시 S22·Android 15) 모두에서 생깁니다.',
      reproHints:
        '1) 3.2.0에서 가챠 1회 실행 2) 결과 화면에서 멈추는지 확인 3) 10연으로도 확인 4) 앱을 다시 켠 뒤 뽑은 아이템이 소지품에 들어왔는지 확인.',
      severity: 'MEDIUM',
      severityReason:
        '앱을 다시 켜면 쓸 수 있고 제보가 3건이라 중간으로 제안합니다. 뽑은 아이템이 들어오지 않았다면 높음으로 올려야 합니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05'],
  },
  {
    id: 'DRF-ISS-004-TICKET',
    kind: 'TICKET',
    issueId: 'ISS-004',
    editable: {
      title: '[3.1.0] 아일랜드에서 리블리가 섬 가장자리 밖으로 나가 돌아오지 않음',
      symptom:
        '자기 아일랜드 화면에서 리블리가 섬 가장자리를 넘어 화면 밖으로 걸어 나가고, 밖에 있는 동안 눌러도 반응하지 않습니다. 앱을 완전히 닫았다 켜면 제자리로 돌아오지만 몇 분 뒤 다시 나간다는 제보가 여러 건 있습니다. 문의 1건(Q-008)은 홈(아바타)도 섬 바깥 자리에 서 있다고 적었습니다. 영향 범위: 3.1.0 출시 뒤 JP 리뷰 5건, KR 리뷰 1건, 가상 문의 3건. Android(Xperia 10 V, 갤럭시 Z 플립5)와 iOS(iPhone 15) 모두에서 제보됐습니다.',
      reproHints:
        '1) 3.1.0 이상에서 자기 아일랜드로 이동 2) 꾸미기에서 섬 오른쪽 아래 자리의 아이템을 큰 아이템으로 바꾸고 저장 3) 섬 화면에서 3~5분 그대로 둠 4) 리블리가 아이템 뒤를 지나 섬 밖으로 나가는지, 나간 뒤 눌러지는지 확인. R-00426은 이 순서로 거의 매번 생긴다고 적었고, Q-006도 오른쪽 끝 아이템을 바꾸고 저장한 뒤부터 생겼다고 적었습니다.',
      severity: 'MEDIUM',
      severityReason:
        '캐릭터를 누를 수 없어 매일 하는 돌보기가 막히지만, 앱을 다시 켜면 돌아오는 임시 방법이 있어 중간으로 제안합니다. 3.1.0 전 기간에는 같은 제보가 0건이었습니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05', 'bug-report#M-04'],
  },
  {
    id: 'DRF-ISS-004-QUESTION',
    kind: 'QUESTION',
    issueId: 'ISS-004',
    editable: {
      body: '불편을 드려 죄송합니다. 리블리가 섬 밖으로 나가는 문제를 확인하고 있습니다. 확인을 위해 아래 내용을 알려 주세요. 1) 기기 모델명과 OS 버전 2) 앱 버전 3) 문제가 생기기 전에 꾸미기에서 아이템을 바꾸셨는지, 바꾸셨다면 섬의 어느 쪽 자리였는지',
    },
    clauseIds: [
      'bug-report#M-01',
      'bug-report#M-02',
      'bug-report#M-03',
      'bug-report#M-04',
    ],
  },
  {
    id: 'DRF-ISS-005-TICKET',
    kind: 'TICKET',
    issueId: 'ISS-005',
    editable: {
      title: '[3.1.0] 물주기 답례로 친구 아일랜드에 갈 때 로딩에서 멈춤',
      symptom:
        '물주기 답례 상대를 누르거나 친구 아일랜드로 이동하면 로딩 화면에서 넘어가지 않습니다. 앱을 강제로 닫으면 다시 쓸 수 있지만 하던 물주기를 처음부터 다시 해야 합니다. 영향 범위: JP 리뷰 5건(3.1.0 전 2건, 후 3건), 가상 문의 2건. Wi-Fi와 모바일 데이터 모두에서 생기고, 3.1.0 전에도 있던 문제입니다.',
      reproHints:
        '1) 물주기 화면에서 답례 상대 목록 열기 2) 상대를 눌러 친구 아일랜드로 이동 3) 로딩 표시가 30초 넘게 이어지는지 확인 4) 상대를 바꿔 10번쯤 반복. 제보자 한 명은 10명 중 1명꼴로 생긴다고 적었습니다(R-00423, Pixel 7a·Android 16). 특정 상대에서만 생기는지는 아직 모릅니다.',
      severity: 'MEDIUM',
      severityReason:
        '매일 쓰는 물주기가 가끔 막히지만 다시 켜면 쓸 수 있고, 업데이트 전후로 건수 차이가 없어 갑자기 늘어난 문제는 아닙니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05', 'bug-report#M-09'],
  },
  {
    id: 'DRF-ISS-005-QUESTION',
    kind: 'QUESTION',
    issueId: 'ISS-005',
    editable: {
      body: '불편을 드려 죄송합니다. 친구 아일랜드로 이동할 때 멈추는 문제를 확인하고 있습니다. 1) 기기 모델명, OS 버전, 앱 버전 2) 모든 친구에게서 생기는지, 특정 친구의 섬에서만 생기는지 3) 멈췄을 때 Wi-Fi와 모바일 데이터 중 어느 쪽이었는지 알려 주세요.',
    },
    clauseIds: [
      'bug-report#M-01',
      'bug-report#M-02',
      'bug-report#M-03',
      'bug-report#M-04',
    ],
  },
  {
    id: 'DRF-ISS-006-TICKET',
    kind: 'TICKET',
    issueId: 'ISS-006',
    editable: {
      title: '[3.1.1] GP 구매 뒤 결제는 끝났는데 GP가 들어오지 않음',
      symptom:
        'GP를 구매하면 스토어 결제는 끝나고 결제 완료 알림도 오지만 게임 안 GP 수가 늘지 않습니다. 앱을 다시 켜거나 시간을 두어도 그대로입니다. 스텝업 GP 세일 2단계에서 생겼다는 제보가 2건, 구매 중 통신 오류 창이 뜬 뒤 생겼다는 제보가 2건입니다. 영향 범위: 11-24부터 JP 리뷰 3건, 가상 문의 3건(결제 수단이 적힌 문의는 Google Play 1건, App Store 1건).',
      reproHints:
        '1) 3.1.1에서 상점의 스텝업 GP 세일 열기 2) 1단계 구매 뒤 2단계 구매 3) 결제 완료 뒤 GP 수가 늘었는지, 앱을 다시 켠 뒤에도 같은지 확인 4) 결제 화면에서 통신을 끊었을 때도 따로 확인. 문의 2건(Q-013, Q-015)의 결제 시각은 운영팀이 결제 기록 확인 요청과 함께 따로 전달합니다.',
      severity: 'HIGH',
      severityReason:
        '돈을 낸 유저가 재화를 받지 못한 상태라 늦어질수록 환불 요청과 낮은 별점으로 이어집니다. 매뉴얼 M-08에 따라 결제 기록 확인을 함께 요청합니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05', 'bug-report#M-08'],
  },
  {
    id: 'DRF-ISS-006-QUESTION',
    kind: 'QUESTION',
    issueId: 'ISS-006',
    editable: {
      body: '불편을 드려 죄송합니다. 결제 내역을 확인하기 위해 아래 내용을 문의 창구로 보내 주세요. 1) 결제한 날짜와 대략의 시각 2) 구매한 상품 이름(예: 스텝업 GP 세일 몇 단계) 3) 결제 수단(Google Play, App Store 등) 4) 사용 중인 기기 모델명, OS 버전, 앱 버전. 카드 번호나 비밀번호는 보내지 마세요.',
    },
    clauseIds: [
      'bug-report#M-01',
      'bug-report#M-02',
      'bug-report#M-03',
      'bug-report#M-08',
    ],
  },
  {
    id: 'DRF-ISS-007-TICKET',
    kind: 'TICKET',
    issueId: 'ISS-007',
    editable: {
      title: '[3.0.0] 산책 시작 10분쯤 뒤 시스템 오류와 함께 앱이 꺼짐',
      symptom:
        '산책을 시작하고 10~15분쯤 지나면 「システムエラーが発生しました」 창이 뜨거나 앱이 바로 꺼집니다. 산책 중에 주운 것이 사라진다는 제보가 있습니다. 5분씩 나눠 산책하면 생기지 않고, 기기가 뜨거울 때 더 잦다는 제보가 있습니다. 영향 범위: 3.0.0 뒤 JP 리뷰 5건, KR 리뷰 1건, 가상 문의 1건(확인된 기기: OPPO Reno9 A, 갤럭시 A54).',
      reproHints:
        '1) 3.0.0 이상에서 산책 시작 2) 화면을 켠 채 15분 넘게 계속 산책 3) 시스템 오류 창이나 앱 종료가 나는지, 그때 기기 온도와 메모리 사용량이 어떤지 확인 4) 5분씩 끊어서 했을 때와 비교.',
      severity: 'MEDIUM',
      severityReason:
        '다시 켜면 쓸 수 있지만 산책으로 모은 것이 사라지고, 한국·일본 양쪽에서 같은 제보가 있어 중간으로 제안합니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05', 'bug-report#M-09'],
  },
  {
    id: 'DRF-ISS-007-QUESTION',
    kind: 'QUESTION',
    issueId: 'ISS-007',
    editable: {
      body: '불편을 드려 죄송합니다. 산책 중 앱이 꺼지는 문제를 확인하고 있습니다. 1) 기기 모델명, OS 버전, 앱 버전 2) 산책을 시작하고 몇 분쯤 뒤에 꺼졌는지 3) 꺼질 때 오류 창이 떴는지, 떴다면 어떤 문구였는지 알려 주세요.',
    },
    clauseIds: [
      'bug-report#M-01',
      'bug-report#M-02',
      'bug-report#M-03',
      'bug-report#M-04',
    ],
  },
  {
    id: 'DRF-ISS-008-TICKET',
    kind: 'TICKET',
    issueId: 'ISS-008',
    editable: {
      title: '[3.1.1] 앱 시작 때 화면 전체가 아래로 밀려 아래쪽 버튼이 잘림',
      symptom:
        '앱을 켜거나 다른 앱에서 돌아오면 화면 전체가 아래로 밀려 아래쪽 메뉴와 확인 버튼이 잘리고 눌리지 않습니다. 앱을 완전히 닫고 다시 열면 돌아옵니다. 영향 범위: 11-25부터 JP 리뷰 4건, 가상 문의 2건. 확인된 기종은 Android(Pixel 9a·Android 16, Galaxy A55, AQUOS wish4·Android 15)뿐이고 iOS 제보는 없습니다.',
      reproHints:
        '1) Android 기기에서 내비게이션을 3버튼으로 설정 2) 앱 시작 3) 기기 홈 화면이나 다른 앱으로 나갔다가 이 앱으로 돌아오기를 몇 차례 반복 4) 화면 아래가 잘리는지 확인. 제스처 내비게이션에서는 덜 생긴다는 제보(R-00487)가 있어 두 설정을 비교해 주세요.',
      severity: 'MEDIUM',
      severityReason:
        '생기면 아무것도 누를 수 없지만 다시 열면 돌아오고, 지금까지는 일부 Android 기기에서만 확인됐습니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05', 'bug-report#M-10'],
  },
  {
    id: 'DRF-ISS-008-QUESTION',
    kind: 'QUESTION',
    issueId: 'ISS-008',
    editable: {
      body: '불편을 드려 죄송합니다. 화면이 아래로 밀리는 문제를 확인하고 있습니다. 1) 기기 모델명과 OS 버전 2) 앱 버전 3) 기기의 내비게이션 방식(화면 아래 버튼 3개 또는 제스처) 4) 앱을 처음 켤 때 생기는지, 다른 앱에서 돌아올 때 생기는지 알려 주세요.',
    },
    clauseIds: [
      'bug-report#M-01',
      'bug-report#M-02',
      'bug-report#M-03',
      'bug-report#M-10',
    ],
  },
  {
    id: 'DRF-ISS-009-TICKET',
    kind: 'TICKET',
    issueId: 'ISS-009',
    editable: {
      title: '[3.0.0] 일부 장소(忘れ去られたサロン)에서 배경 음악이 나오지 않음',
      symptom:
        '「忘れ去られたサロン」 같은 일부 장소에 들어가면 배경 음악만 나오지 않고, 다른 장소로 나오면 다시 나옵니다. 소리 설정은 켜져 있습니다. 영향 범위: JP 리뷰 2건, KR 리뷰 1건, 가상 문의 2건(iPad·iPadOS 26 포함). 블루투스 이어폰을 빼면 나온다는 제보가 1건 있어 출력 장치와의 관계는 아직 모릅니다.',
      reproHints:
        '1) 3.0.0 이상에서 「忘れ去られたサロン」에 들어감 2) 배경 음악이 나오는지 확인 3) 블루투스 이어폰을 연결한 상태와 뺀 상태에서 각각 확인 4) 다른 장소로 나갔다 다시 들어와 확인.',
      severity: 'LOW',
      severityReason:
        '소리만 나오지 않고 게임 진행에는 지장이 없습니다. 매뉴얼 M-12에 따라 다음 주 묶음 전달로 제안합니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-12'],
  },
  {
    id: 'DRF-ISS-009-QUESTION',
    kind: 'QUESTION',
    issueId: 'ISS-009',
    editable: {
      body: '불편을 드려 죄송합니다. 배경 음악이 나오지 않는 문제를 확인하고 있습니다. 1) 음악이 나오지 않는 장소 이름 2) 기기 모델명, OS 버전, 앱 버전 3) 이어폰이나 블루투스 스피커를 연결한 상태였는지 알려 주세요.',
    },
    clauseIds: [
      'bug-report#M-01',
      'bug-report#M-02',
      'bug-report#M-03',
      'bug-report#M-04',
    ],
  },
]

/** 초안 종류마다 고칠 수 있는 칸 (1.4) */
export const EDITABLE_KEYS: Record<DraftKind, readonly string[]> = {
  TICKET: ['title', 'symptom', 'reproHints', 'severity', 'severityReason'],
  QUESTION: ['body'],
}

/* ------------------------------------------------------------------ */
/* 준비 카드 (1.5)                                                        */
/* ------------------------------------------------------------------ */

export interface FixturePrepItem {
  id: string
  seq: number
  changeItem: {
    id: string
    kind: string
    title: string
    description: string
    synthetic: boolean
  }
  basisType: 'PAST_ISSUE' | 'MANUAL' | 'NONE'
  basisReason: string
  /** PAST_ISSUE일 때 근거 이슈 ID */
  observedIssueId: string | null
  linkedChange: {
    id: string
    kind: string
    title: string
    updateLabel: string
    synthetic: boolean
  } | null
  clauseIds: string[]
  editable: PrepCardItemEditable
}

export interface FixturePrepCard {
  id: string
  updateId: string
  runId: string
  basisAt: string
  synthetic: boolean
  items: FixturePrepItem[]
}

export const PREP_CARD_EDITABLE_KEYS: readonly (keyof PrepCardItemEditable)[] =
  [
    'expectedInquiries',
    'preCheckRequest',
    'answerTemplateKo',
    'answerTemplateJa',
    'answerTemplateJaKo',
    'watchItem',
  ]

export const PREP_CARDS: readonly FixturePrepCard[] = [
  {
    id: 'PRC-livly-3.3.0-r1',
    updateId: 'UPD-livly-3.3.0',
    runId: 'RUN-prc-livly-3.3.0',
    basisAt: '2026-12-09T03:00:00Z',
    synthetic: true,
    items: [
      {
        id: 'PCI-001',
        seq: 1,
        changeItem: {
          id: 'CHG-livly-3.3.0-01',
          kind: 'EVENT',
          title: '유료 구역 신규 이벤트',
          description:
            '유료 구역(GLL)에 새 이벤트 공간을 열고 기간 한정 아이템을 배포합니다. 이벤트 기간에는 유료 회원이 아닌 유저도 이벤트 공간까지 들어갈 수 있습니다.',
          synthetic: true,
        },
        basisType: 'PAST_ISSUE',
        basisReason:
          '지난 3.1.0의 유료 구역 이벤트(GLL 무료 체험) 뒤 유료 구역 진입 오류 제보가 0건에서 10건으로 늘었던 기록이 있어 근거로 골랐습니다. 이번에도 유료 회원이 아닌 유저가 한꺼번에 유료 구역에 들어옵니다.',
        observedIssueId: 'ISS-001',
        linkedChange: {
          id: 'CHG-livly-3.1.0-01',
          kind: 'EVENT',
          title: 'GLL 무료 체험 이벤트 시작',
          updateLabel: '3.1.0',
          synthetic: true,
        },
        clauseIds: ['bug-report#M-07'],
        editable: {
          expectedInquiries: [
            '유료 구역에 들어가면 타이틀 화면으로 돌아가요.',
            '이벤트 아이템을 받지 못했어요.',
            '이벤트 공간에서 다음 방으로 넘어가면 오류가 나요.',
            '오류 때문에 이벤트에 못 들어갔는데 기간을 늘려 주나요?',
          ],
          preCheckRequest:
            '출시 전에 유료 구역(GLL) 진입 경로와 이벤트 공간 이동을 실제 기기에서 확인해 주세요. 지난 3.1.0 때는 맵에서 GLL을 고른 직후, 또는 입구 다음 방으로 넘어갈 때 오류가 났다는 제보가 있었습니다. 유료 회원 계정과 회원이 아닌 계정 각각으로, Android와 iOS 한 대씩에서 확인해 주시면 됩니다.',
          answerTemplateKo:
            '불편을 드려 죄송합니다. 유료 구역에 들어갈 때 생기는 문제를 확인하고 있습니다. 사용 중인 기기 모델명과 OS 버전, 오류가 난 장소(맵에서 들어갈 때인지, 이벤트 공간 안에서 이동할 때인지)를 알려 주시면 확인에 도움이 됩니다. 이벤트 기간 연장이나 보상 여부는 아직 정해진 것이 없습니다. 정해지면 공지로 안내하겠습니다.',
          answerTemplateJa:
            'ご不便をおかけして申し訳ございません。有料エリアに入る際の不具合を確認しております。お使いの機種名とOSのバージョン、エラーが起きた場所(マップから入るときか、イベント会場の中で移動するときか)をお知らせいただけますと確認の助けになります。イベント期間の延長や補填の有無は、現時点では決まっておりません。決まり次第、お知らせにてご案内いたします。',
          answerTemplateJaKo:
            '불편을 드려 죄송합니다. 유료 구역에 들어갈 때의 문제를 확인하고 있습니다. 사용 중인 기종명과 OS 버전, 오류가 난 장소(맵에서 들어갈 때인지, 이벤트 공간 안에서 이동할 때인지)를 알려 주시면 확인에 도움이 됩니다. 이벤트 기간 연장이나 보상 여부는 지금은 정해지지 않았습니다. 정해지면 공지로 안내하겠습니다.',
          watchItem:
            '유료 구역 진입 뒤 타이틀 화면으로 돌아간다는 제보, 이벤트 아이템을 받지 못했다는 문의',
        },
      },
      {
        id: 'PCI-002',
        seq: 2,
        changeItem: {
          id: 'CHG-livly-3.3.0-02',
          kind: 'FEATURE',
          title: '상점 화면 디자인 변경',
          description:
            '상점 화면의 상품 배치와 버튼 모양을 바꿉니다. 분류 탭이 화면 위쪽으로 옮겨지고, 상품 카드가 한 줄에 세 개씩 놓입니다.',
          synthetic: true,
        },
        basisType: 'NONE',
        basisReason:
          '화면 배치만 바꾸는 변경이라 맞는 지난 이슈나 매뉴얼 조항을 찾지 못해 일반 점검으로 둡니다.',
        observedIssueId: null,
        linkedChange: null,
        clauseIds: [],
        editable: {
          expectedInquiries: [
            '상점에서 사던 상품을 찾을 수 없어요.',
            '버튼 위치가 바뀌어서 다른 상품을 눌렀어요.',
            '작은 화면에서 상품 이름이 잘려 보여요.',
          ],
          preCheckRequest:
            '바뀐 상점 화면에서 기존 상품이 모두 보이는지, 작은 화면 기기와 태블릿에서 상품 이름과 버튼이 잘리지 않는지 확인해 주세요.',
          answerTemplateKo:
            '이번 업데이트로 상점 화면 배치가 바뀌었습니다. 상품은 화면 위쪽 분류 탭에서 찾을 수 있습니다. 찾으시는 상품이 보이지 않으면 상품 이름을 알려 주세요.',
          answerTemplateJa:
            '今回のアップデートでショップ画面の配置が変わりました。商品は画面上部の分類タブからお探しいただけます。お探しの商品が見つからない場合は、商品名をお知らせください。',
          answerTemplateJaKo:
            '이번 업데이트로 상점 화면 배치가 바뀌었습니다. 상품은 화면 위쪽 분류 탭에서 찾을 수 있습니다. 찾으시는 상품이 보이지 않으면 상품 이름을 알려 주세요.',
          watchItem: '상점 화면에서 상품을 찾지 못하거나 잘못 눌렀다는 문의',
        },
      },
    ],
  },
]

/** 준비 카드 재생 단계 (1.6의 네 단계) */
export const PREP_RUN_STEPS: readonly StepCompleted[] = [
  {
    seq: 1,
    step: 'READ_NOTE',
    label: '릴리스 노트 읽기',
    status: 'DONE',
    summary: '변경 항목 2개: 유료 구역 신규 이벤트, 상점 화면 디자인 변경',
  },
  {
    seq: 2,
    step: 'FIND_ISSUES',
    label: '지난 이슈 찾기',
    status: 'DONE',
    summary: "유료 구역 신규 이벤트: 후보 이슈 2개 (비슷한 글에서: '타이틀 복귀 오류') · 상점 화면 디자인 변경: 후보 이슈 0개",
  },
  {
    seq: 3,
    step: 'PICK_BASIS',
    label: '근거 고르기',
    status: 'DONE',
    summary: "유료 구역 신규 이벤트: 지난 이슈 '타이틀 복귀 오류' · 상점 화면 디자인 변경: 근거 없음",
  },
  {
    seq: 4,
    step: 'BUILD_CARD',
    label: '카드 만들기',
    status: 'DONE',
    summary: '항목 2개 작성, 근거 건수 채움',
  },
]
