import { describe, expect, it } from 'vitest'
import { FINDING_BY_CODE, FINDINGS, findingForCode } from './findings'

describe('findingForCode', () => {
  it.each([
    ['PARTICIPATION_LOCKED', 'F-1'],
    ['SHARES_NOT_BACKED', 'F-1'],
    ['FORMATION_APPROVAL_VOIDED', 'F-2'],
    ['CONTRIBUTIONS_DO_NOT_MATCH_AMOUNT', 'F-3'],
    ['RESPECIFIED_TOTAL_MISMATCH', 'F-3'],
    ['ANSWER_ALREADY_CONFIRMED', 'F-4'],
    ['EARLIER_ROW_UNPAID', 'F-5'],
  ])('%s は %s の修正版のガード', (code, id) => {
    expect(findingForCode(code)?.id).toBe(id)
  })

  it('発見事項と関係のないコードと、code のない拒否には発見事項がない', () => {
    expect(findingForCode('NOT_EXECUTION_DATE')).toBeNull()
    expect(findingForCode('APPROVAL_NOT_IN_REVIEW')).toBeNull()
    expect(findingForCode('VALIDATION_FAILED')).toBeNull()
    expect(findingForCode(null)).toBeNull()
  })

  it('対応表の行き先はすべて発見事項の表にある', () => {
    for (const id of Object.values(FINDING_BY_CODE)) {
      expect(FINDINGS[id].id).toBe(id)
    }
  })
})
