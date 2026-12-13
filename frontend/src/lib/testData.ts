// 테스트에서 쓰는 만들어 둔 값 (화면 코드는 쓰지 않는다)
import type { Count, Post } from '@/api/types'

export function makeCount(over: Partial<Count> = {}): Count {
  return {
    market: 'JP',
    before: { related: 0, total: 23, versionUnknown: 0, from: '2026-11-03', to: '2026-11-16' },
    after: { related: 10, total: 28, versionUnknown: 1, from: '2026-11-17', to: '2026-11-30' },
    verdict: 'INCREASE',
    outOfRangeReason: null,
    ...over,
  }
}

export function makePost(over: Partial<Post> = {}): Post {
  return {
    id: 'P1',
    channel: 'REVIEW',
    market: 'JP',
    lang: 'ja',
    postedOn: '2026-11-20',
    rating: 1,
    appVersion: '3.1.0',
    excerpt: '타이틀로 돌아가요',
    excerptTruncated: false,
    excerptKo: null,
    summary: null,
    synthetic: false,
    result: 'ATTACHED',
    holdReason: null,
    typeLabel: 'BUG',
    symptomKo: null,
    stage: null,
    reason: '같은 증상',
    urgency: 'HIGH',
    urgencyReason: '유료 구역 이용 불가',
    issueId: 'ISS-1',
    moved: false,
    ...over,
  }
}
