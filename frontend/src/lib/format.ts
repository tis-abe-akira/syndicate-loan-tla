/** 画面に出す数と日付の書き方。金額は円単位の整数(バックエンドの NUMERIC(15,0))。 */

const amountFormat = new Intl.NumberFormat('ja-JP', { maximumFractionDigits: 0 })

/** 1234567 → "1,234,567"。表の列は見出しに(円)を書き、この形で右にそろえる。 */
export function formatAmount(amount: number): string {
  return amountFormat.format(amount)
}

/** 1234567 → "1,234,567 円"。文中や見出しの金額。 */
export function formatYen(amount: number): string {
  return `${formatAmount(amount)} 円`
}

/** 0.6 → "60.0%"。分母が 0 のときは呼ぶ側で避ける。 */
export function formatShare(ratio: number): string {
  return `${(ratio * 100).toFixed(1)}%`
}

/** 年利(パーセントの数)。1.5 → "1.5%"。 */
export function formatRate(percent: number): string {
  return `${percent}%`
}

const WEEKDAYS = ['日', '月', '火', '水', '木', '金', '土'] as const

/** "2026-12-10" → "2026-12-10(木)"。 */
export function formatDateWithWeekday(isoDate: string): string {
  const [y, m, d] = isoDate.split('-').map(Number)
  const weekday = WEEKDAYS[new Date(Date.UTC(y!, m! - 1, d!)).getUTCDay()]
  return `${isoDate}(${weekday})`
}

/** "2026-12-10T09:00:00" → "2026-12-10 09:00"。バックエンドは日本時間の壁時計の時刻を時差なしで返す。 */
export function formatDateTime(isoDateTime: string): string {
  return isoDateTime.slice(0, 16).replace('T', ' ')
}

/**
 * 入力欄の金額を読む。"1,000,000" や " 500000 " を許し、0 以上の整数でなければ null。
 * 空欄は null(呼ぶ側が 0 とみなすか、入力を求めるかを決める)。
 */
export function parseAmount(input: string): number | null {
  const normalized = input.replace(/[,\s]/g, '')
  if (!/^\d+$/.test(normalized)) return null
  const value = Number(normalized)
  return Number.isSafeInteger(value) ? value : null
}
