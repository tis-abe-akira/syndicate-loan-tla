/**
 * ISO 形式の日付("2026-12-10")の計算。時差の影響を受けないよう UTC の暦で数える。
 * 月の加算は Java の LocalDate.plusMonths と同じく、月末にない日は月末にそろえる(返済日の決め方と同じ)。
 */

function toUtc(isoDate: string): Date {
  const [y, m, d] = isoDate.split('-').map(Number)
  return new Date(Date.UTC(y!, m! - 1, d!))
}

function toIso(date: Date): string {
  return date.toISOString().slice(0, 10)
}

export function addDays(isoDate: string, days: number): string {
  const date = toUtc(isoDate)
  date.setUTCDate(date.getUTCDate() + days)
  return toIso(date)
}

export function addMonths(isoDate: string, months: number): string {
  const date = toUtc(isoDate)
  const day = date.getUTCDate()
  const first = new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + months, 1))
  const lastDay = new Date(Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0)).getUTCDate()
  first.setUTCDate(Math.min(day, lastDay))
  return toIso(first)
}

/** 手元の時計の今日(日本時間)。開発用の時計の API がないときの代わり。 */
export function localToday(now: Date = new Date()): string {
  return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Tokyo' }).format(now)
}
