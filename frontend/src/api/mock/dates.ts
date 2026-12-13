// 가짜 응답 계층에서 쓰는 날짜 계산. 날짜는 YYYY-MM-DD 문자열이고 시간대 변환을 하지 않는다(요구사항 C-2).

const MS_PER_DAY = 24 * 60 * 60 * 1000

/** YYYY-MM-DD에 n일을 더한다(음수면 뺀다). */
export function addDays(date: string, days: number): string {
  const time = Date.parse(`${date}T00:00:00Z`) + days * MS_PER_DAY
  return new Date(time).toISOString().slice(0, 10)
}

/** from ≤ date ≤ to (YYYY-MM-DD는 글자순 비교가 날짜순과 같다) */
export function isWithin(date: string, from: string, to: string): boolean {
  return date >= from && date <= to
}
