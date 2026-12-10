import { describe, expect, it } from 'vitest'
import { addDays, addMonths, localToday } from './dates'

describe('addDays', () => {
  it('月と年をまたぐ', () => {
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01')
    expect(addDays('2027-03-01', -1)).toBe('2027-02-28')
  })
})

describe('addMonths', () => {
  it('同じ日にする', () => {
    expect(addMonths('2026-12-10', 1)).toBe('2027-01-10')
    expect(addMonths('2026-12-10', 12)).toBe('2027-12-10')
  })

  it('月末にない日は月末にそろえる(LocalDate.plusMonths と同じ)', () => {
    expect(addMonths('2027-01-31', 1)).toBe('2027-02-28')
    expect(addMonths('2028-01-31', 1)).toBe('2028-02-29')
    expect(addMonths('2026-08-31', 1)).toBe('2026-09-30')
  })
})

describe('localToday', () => {
  it('日本時間の日付', () => {
    // UTC 2026-12-09 15:30 は日本時間 2026-12-10 0:30
    expect(localToday(new Date(Date.UTC(2026, 11, 9, 15, 30)))).toBe('2026-12-10')
  })
})
