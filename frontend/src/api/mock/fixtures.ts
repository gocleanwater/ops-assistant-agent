// 데모용 가상 데이터입니다. 실제 ENSAPIA의 기록이나 규정이 아닙니다.
// 가짜 응답 계층(src/api/mock)의 고정 데이터. 숫자는 시연 조건(SC-1~SC-5)에 맞춰 정했다.
// 리뷰 본문은 실제 리뷰가 아니라 직접 지은 자리 채움 문장이다. 계약(04-api 0.3)대로 REVIEW는 synthetic: false로 두고,
// 가짜 응답 모드라는 표시는 화면이 따로 띄운다.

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
} as const

/** ISS-003 리뷰는 본문에 기기·OS·조작이 있다. APP_VERSION은 버전 칸으로 확인됨(기능명세서 3.3 ④ ①) */
const ISS003_INFO_CHECKS: Partial<Record<InfoKey, InfoCheck>> = {
  DEVICE: 'CONFIRMED',
  OS_VERSION: 'CONFIRMED',
  REPRO_STEPS: 'CONFIRMED',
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
    body: 'Galaxy S23(Android 14)でGLLに入ろうとするとエラーが出て、タイトル画面に戻されます。何度やっても同じです。',
    infoChecks: { DEVICE: 'CONFIRMED', OS_VERSION: 'CONFIRMED' },
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00415',
    postedOn: '2026-11-18',
    appVersion: '3.1.0',
    body: 'アップデートしてから有料エリアに入るたびにタイトルへ戻ります。',
    infoChecks: { REPRO_STEPS: 'MISSING' },
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00421',
    postedOn: '2026-11-19',
    appVersion: '3.1.0',
    rating: 2,
    body: 'GLLに入った瞬間エラー表示が出て、そのままタイトルに戻りました。',
    infoChecks: { DEVICE: 'MISSING' },
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00430',
    postedOn: '2026-11-20',
    appVersion: '3.1.0',
    body: '有料エリアに入れません。課金したのに毎回タイトル画面に戻ってしまいます。',
    infoChecks: { REPRO_STEPS: null },
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00437',
    postedOn: '2026-11-21',
    appVersion: null,
    body: 'エリア移動のときにエラーが出てタイトルに戻されます。',
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00444',
    postedOn: '2026-11-22',
    appVersion: '3.1.0',
    rating: 2,
    body: '無料体験のGLLに入ろうとしたらエラーになり、タイトルに戻りました。',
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
    body: 'GLLへ移動するとエラーコードが出てタイトルへ戻されます。',
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00468',
    postedOn: '2026-11-27',
    appVersion: '3.1.1',
    rating: 2,
    body: '有料エリアに入ると落ちてタイトル画面からやり直しです。',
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
    body: 'GLLに入れない状態が続いています。毎回タイトルに戻ります。',
  }),
  review({
    ...ISS001_JUDGMENT,
    id: 'R-00495',
    postedOn: '2026-12-02',
    appVersion: '3.2.0',
    rating: 2,
    body: '有料エリアに入った途端エラーでタイトルへ戻る。',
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
    body: 'GLLに入るとエラーになりタイトルに戻ります。機種はPixel 7、アプリは最新版です。',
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
    appVersion: '2.9.5',
    rating: 2,
    result: 'NEW_ISSUE',
    reason: '같은 증상의 기존 이슈가 없어 새 이슈로 만들었습니다.',
    body: '時間の更新に失敗しましたと出て、先に進めないことがあります。',
  }),
  review({
    ...ISS002_JUDGMENT,
    id: 'R-00318',
    postedOn: '2026-11-05',
    appVersion: '3.0.0',
    body: 'AQUOS sense8で起動すると時間の更新に失敗と表示されます。',
    infoChecks: { DEVICE: 'CONFIRMED' },
  }),
  review({
    ...ISS002_JUDGMENT,
    id: 'R-00322',
    postedOn: '2026-11-07',
    appVersion: '3.0.0',
    body: 'アップデート後、時間更新のエラーが頻繁に出ます。',
  }),
  review({
    ...ISS002_JUDGMENT,
    id: 'R-00330',
    postedOn: '2026-11-09',
    appVersion: '3.0.0',
    rating: 2,
    body: '「時間の更新に失敗しました」が毎回出ます。',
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
    body: '起動するたびに時間更新の失敗メッセージが出ます。',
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
    body: 'iPhone 13(iOS 17)でガチャを1回引いたあと、結果画面で止まって動かなくなります。',
    infoChecks: ISS003_INFO_CHECKS,
  }),
  review({
    ...ISS003_JUDGMENT,
    id: 'R-00486',
    postedOn: '2026-11-30',
    appVersion: '3.2.0',
    body: 'Pixel 8(Android 14)でガチャを10連で引くと結果の画面でフリーズします。',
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
    body: '갤럭시 S22(안드로이드 14)에서 가챠를 한 번 돌리면 결과 화면에서 멈추고 아무것도 누를 수 없어요.',
    infoChecks: ISS003_INFO_CHECKS,
  }),

  // 보류함: REVIEW 3건, INQUIRY 1건
  review({
    id: 'R-00402',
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

  // 묶이지 않은 글(NOT_GROUPED): 긴급 높음 REVIEW 2건, 그 밖 2건
  review({
    id: 'R-00399',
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

export const PENDING_REPLAYS: readonly PendingReplay[] = [
  {
    postId: 'Q-021',
    runId: 'RUN-post-Q-021',
    summaryAfter:
      '유료 구역(GLL)에 들어가면 오류가 나고 타이틀 화면으로 돌아간다는 제보가 3.1.0 출시 뒤 일본 리뷰에서 늘었습니다. 한국어 가상 문의가 1건 더 붙어 한국어·일본어 문의 모두 같은 증상을 적었습니다.',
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
      '3.0.0 출시 뒤 앱을 켜면 시간 갱신 실패 메시지가 뜨고 넘어가지 않는다는 제보가 일본 리뷰에 이어집니다. 한국어 가상 문의가 1건 더 붙었습니다.',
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
      '유료 구역(GLL)에 들어가면 오류가 나고 타이틀 화면으로 돌아간다는 제보가 3.1.0 출시 뒤 일본 리뷰에서 늘었습니다. 한국어·일본어 가상 문의도 같은 증상을 적었습니다.',
    relatedChangeItem: {
      id: 'CHG-livly-3.1.0-01',
      kind: 'EVENT',
      title: 'GLL 무료 체험 이벤트 시작',
      synthetic: true,
    },
    reason:
      '3.1.0의 GLL 무료 체험 이벤트로 유료 구역에 들어가는 유저가 늘었을 가능성이 있습니다. 같은 시기에 유료 구역 진입 오류 제보가 늘어 관련 가능성 항목으로 표시합니다.',
    actions: [
      {
        kind: 'QUESTION',
        text: '기기 정보가 없는 제보자에게 기기 모델명과 OS 버전을 묻습니다.',
        clause: clauseRef('bug-report#M-01'),
        owner: '운영팀',
        due: null,
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '유료 구역 진입 재현 절차를 정리해 개발팀에 티켓으로 전달합니다.',
        clause: clauseRef('bug-report#M-05'),
        owner: '개발팀',
        due: '같은 증상 제보 5건 이상일 때',
        done: false,
      },
      {
        kind: 'NEXT_STEP',
        text: 'GLL 무료 체험 이벤트 기간의 결제 기록 확인을 요청합니다.',
        clause: clauseRef('bug-report#M-06'),
        owner: null,
        due: null,
        done: null,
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
      '3.0.0 출시 뒤 앱을 켜면 시간 갱신 실패 메시지가 뜨고 넘어가지 않는다는 제보가 일본 리뷰에 이어집니다.',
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
        text: '기기 정보가 없는 제보자에게 기기 모델명을 묻습니다.',
        clause: clauseRef('bug-report#M-01'),
        owner: '운영팀',
        due: null,
        done: null,
      },
      {
        kind: 'NEXT_STEP',
        text: '시간 갱신 실패가 나는 기기 목록을 정리해 개발팀에 전달합니다.',
        clause: clauseRef('bug-report#M-05'),
        owner: null,
        due: null,
        done: null,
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
      '가챠를 돌리면 결과 화면에서 멈춘다는 제보가 일본·한국 리뷰에 있습니다. 제보한 리뷰의 앱 버전은 모두 3.2.0입니다.',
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
    ],
    ticketDraftId: 'DRF-ISS-003-TICKET',
    questionDraftId: null,
  },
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
        '유료 구역(GLL)에 들어가면 오류 창이 뜨고 타이틀 화면으로 돌아갑니다. 3.1.0 출시 뒤 일본 리뷰에서 같은 제보가 이어집니다.',
      reproHints:
        '1) 3.1.0 이상에서 로그인 2) 섬 화면에서 GLL로 이동 3) 오류 창 뒤 타이틀 화면으로 돌아가는지 확인. 무료 체험 이벤트 대상 계정에서 먼저 확인해 주세요.',
      severity: 'HIGH',
      severityReason:
        '돈을 내고 산 구역에 들어갈 수 없다는 제보가 후 기간에 10건 있습니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05', 'bug-report#M-06'],
  },
  {
    id: 'DRF-ISS-001-QUESTION',
    kind: 'QUESTION',
    issueId: 'ISS-001',
    editable: {
      body: '불편을 드려 죄송합니다. 확인을 위해 사용 중인 기기 모델명, OS 버전, 앱 버전, 오류가 나기 직전에 하신 조작을 알려 주세요.',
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
        '앱을 켜면 시간 갱신 실패 메시지가 뜨고 다음 화면으로 넘어가지 않습니다.',
      reproHints:
        '1) 3.0.0 이상에서 앱 시작 2) 시간 갱신 메시지가 뜨는지 확인 3) 앱을 다시 켜도 같은지 확인.',
      severity: 'MEDIUM',
      severityReason:
        '다시 켜면 쓸 수 있다는 제보가 많지만 후 기간에 리뷰 5건이 있습니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05'],
  },
  {
    id: 'DRF-ISS-002-QUESTION',
    kind: 'QUESTION',
    issueId: 'ISS-002',
    editable: {
      body: '불편을 드려 죄송합니다. 확인을 위해 사용 중인 기기 모델명, OS 버전, 앱 버전, 메시지가 뜨기 직전에 하신 조작을 알려 주세요.',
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
      symptom: '가챠를 돌린 뒤 결과 화면에서 멈추고 아무것도 누를 수 없습니다.',
      reproHints: '1) 3.2.0에서 가챠 1회 실행 2) 결과 화면에서 멈추는지 확인.',
      severity: 'MEDIUM',
      severityReason:
        '앱을 다시 켜면 쓸 수 있고 제보가 3건이라 중간으로 제안합니다.',
    },
    baseDateNote: BASE_DATE_NOTE_ESTIMATED,
    clauseIds: ['bug-report#M-05'],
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
            '유료 구역(GLL)에 새 이벤트 공간을 열고 기간 한정 아이템을 배포합니다.',
          synthetic: true,
        },
        basisType: 'PAST_ISSUE',
        basisReason:
          '지난 3.1.0의 유료 구역 이벤트 뒤 유료 구역 진입 오류 제보가 늘었던 기록이 있어 근거로 골랐습니다.',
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
          ],
          preCheckRequest:
            '출시 전에 유료 구역(GLL) 진입 경로와 이벤트 공간 이동을 실제 기기에서 확인해 주세요.',
          answerTemplateKo:
            '불편을 드려 죄송합니다. 유료 구역에 들어갈 때 생기는 문제를 확인하고 있습니다. 사용 중인 기기 모델명과 OS 버전을 알려 주시면 확인에 도움이 됩니다.',
          answerTemplateJa:
            'ご不便をおかけして申し訳ございません。有料エリアに入る際の不具合を確認しております。お使いの機種名とOSのバージョンをお知らせいただけますと確認の助けになります。',
          answerTemplateJaKo:
            '불편을 드려 죄송합니다. 유료 구역에 들어갈 때의 문제를 확인하고 있습니다. 사용 중인 기종명과 OS 버전을 알려 주시면 확인에 도움이 됩니다.',
          watchItem: '유료 구역 진입 뒤 타이틀 화면으로 돌아간다는 제보',
        },
      },
      {
        id: 'PCI-002',
        seq: 2,
        changeItem: {
          id: 'CHG-livly-3.3.0-02',
          kind: 'FEATURE',
          title: '상점 화면 디자인 변경',
          description: '상점 화면의 상품 배치와 버튼 모양을 바꿉니다.',
          synthetic: true,
        },
        basisType: 'NONE',
        basisReason:
          '이 변경과 맞는 지난 이슈나 매뉴얼 조항을 찾지 못해 일반 점검으로 둡니다.',
        observedIssueId: null,
        linkedChange: null,
        clauseIds: [],
        editable: {
          expectedInquiries: ['상점에서 사던 상품을 찾을 수 없어요.'],
          preCheckRequest:
            '바뀐 상점 화면에서 기존 상품이 모두 보이는지 확인해 주세요.',
          answerTemplateKo:
            '이번 업데이트로 상점 화면 배치가 바뀌었습니다. 상품은 화면 위쪽 분류에서 찾을 수 있습니다.',
          answerTemplateJa:
            '今回のアップデートでショップ画面の配置が変わりました。商品は画面上部の分類からお探しいただけます。',
          answerTemplateJaKo:
            '이번 업데이트로 상점 화면 배치가 바뀌었습니다. 상품은 화면 위쪽 분류에서 찾을 수 있습니다.',
          watchItem: '상점 화면에서 상품을 찾지 못한다는 문의',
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
