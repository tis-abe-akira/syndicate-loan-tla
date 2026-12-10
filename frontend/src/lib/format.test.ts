import { describe, expect, it } from 'vitest'
import { formatAmount, formatDateTime, formatDateWithWeekday, formatRate, formatShare, formatYen, parseAmount } from './format'

describe('金額', () => {
  it('3 桁ごとに区切る', () => {
    expect(formatAmount(0)).toBe('0')
    expect(formatAmount(1_000_000)).toBe('1,000,000')
    expect(formatYen(450_000)).toBe('450,000 円')
  })

  it('入力欄の金額は区切りと空白を許し、0 以上の整数だけを読む', () => {
    expect(parseAmount('1,000,000')).toBe(1_000_000)
    expect(parseAmount(' 500000 ')).toBe(500_000)
    expect(parseAmount('0')).toBe(0)
    expect(parseAmount('')).toBeNull()
    expect(parseAmount('-1')).toBeNull()
    expect(parseAmount('1.5')).toBeNull()
    expect(parseAmount('12a')).toBeNull()
    expect(parseAmount('99999999999999999999')).toBeNull()
  })
})

describe('割合と利率', () => {
  it('割合は小数 1 桁のパーセント', () => {
    expect(formatShare(0.6)).toBe('60.0%')
    expect(formatShare(1 / 3)).toBe('33.3%')
  })

  it('年利はパーセントの数をそのまま', () => {
    expect(formatRate(1.5)).toBe('1.5%')
  })
})

describe('日付', () => {
  it('曜日を添える', () => {
    expect(formatDateWithWeekday('2026-12-10')).toBe('2026-12-10(木)')
    expect(formatDateWithWeekday('2027-01-01')).toBe('2027-01-01(金)')
  })

  it('日時は分まで', () => {
    expect(formatDateTime('2026-12-10T09:00:00')).toBe('2026-12-10 09:00')
    expect(formatDateTime('2026-12-10T09:00:00.123456')).toBe('2026-12-10 09:00')
  })
})
