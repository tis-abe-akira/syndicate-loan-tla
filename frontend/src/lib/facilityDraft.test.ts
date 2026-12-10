import { describe, expect, it } from 'vitest'
import type { DealView } from '../api/client'
import { checkDraft, facilityRequest, initialFacilityDraft } from './facilityDraft'

function deal(overrides: Partial<DealView> = {}): DealView {
  return {
    id: 10,
    borrowerOrganizationId: 1,
    borrowerName: 'サンプル商事',
    leadOrganizationId: 2,
    leadName: 'リード銀行',
    purpose: '設備資金',
    currency: 'JPY',
    status: 'PREPARING',
    version: 3,
    participants: [
      { organizationId: 3, organizationName: '出資銀行A', role: 'INVESTOR', status: 'ACCEPTED', commitmentAmount: 600_000 },
      { organizationId: 2, organizationName: 'リード銀行', role: 'LEAD_ARRANGER', status: 'ACCEPTED', commitmentAmount: null },
      { organizationId: 4, organizationName: '出資銀行B', role: 'INVESTOR', status: 'INVITED', commitmentAmount: null },
      { organizationId: 5, organizationName: '出資銀行C', role: 'INVESTOR', status: 'DECLINED', commitmentAmount: null },
    ],
    facility: null,
    approvals: [],
    ...overrides,
  }
}

describe('initialFacilityDraft', () => {
  it('リード銀行を先に、応諾した出資者だけを行にし、期間は今日から 1 年', () => {
    const draft = initialFacilityDraft(deal(), '2026-12-10')
    expect(draft.startDate).toBe('2026-12-10')
    expect(draft.endDate).toBe('2027-12-10')
    expect(draft.shares).toEqual([
      { organizationId: 2, organizationName: 'リード銀行', role: 'LEAD_ARRANGER', commitmentAmount: null, amount: '' },
      { organizationId: 3, organizationName: '出資銀行A', role: 'INVESTOR', commitmentAmount: 600_000, amount: '' },
    ])
  })

  it('今のファシリティがあれば、その期間と持分から始める', () => {
    const draft = initialFacilityDraft(
      deal({
        facility: {
          id: 20,
          startDate: '2026-12-01',
          endDate: '2027-06-01',
          status: 'DRAFT',
          commitmentAmount: 800_000,
          shares: [
            { organizationId: 3, organizationName: '出資銀行A', amount: 500_000 },
            { organizationId: 2, organizationName: 'リード銀行', amount: 300_000 },
          ],
        },
      }),
      '2026-12-10',
    )
    expect(draft.startDate).toBe('2026-12-01')
    expect(draft.shares.map((r) => r.amount)).toEqual(['300000', '500000'])
  })
})

describe('checkDraft', () => {
  const base = initialFacilityDraft(deal(), '2026-12-10')

  it('コミットメント額は持分の合計で、空欄は 0', () => {
    const check = checkDraft({ ...base, shares: [{ ...base.shares[0]!, amount: '200,000' }, { ...base.shares[1]!, amount: '' }] })
    expect(check).toEqual({ commitment: 200_000, overCommitment: [], blocked: null })
  })

  it('応諾額を超える出資者の持分を示す(送るかどうかはバックエンドが決める)', () => {
    const check = checkDraft({ ...base, shares: [base.shares[0]!, { ...base.shares[1]!, amount: '700000' }] })
    expect(check.overCommitment).toEqual([3])
    expect(check.blocked).toBeNull()
  })

  it('数でない入力と空の期間は送らない', () => {
    expect(checkDraft({ ...base, shares: [{ ...base.shares[0]!, amount: '二十万' }, base.shares[1]!] }).blocked).toBe(
      'リード銀行 の持分を 0 以上の整数にする',
    )
    expect(checkDraft({ ...base, endDate: '' }).blocked).toBe('引き出せる期間の始まりと終わりを入れる')
  })
})

describe('facilityRequest', () => {
  it('空欄を 0 として、全行の持分を送る', () => {
    const draft = initialFacilityDraft(deal(), '2026-12-10')
    expect(facilityRequest({ ...draft, shares: [{ ...draft.shares[0]!, amount: '1,000' }, draft.shares[1]!] })).toEqual({
      startDate: '2026-12-10',
      endDate: '2027-12-10',
      shares: [
        { organizationId: 2, amount: 1000 },
        { organizationId: 3, amount: 0 },
      ],
    })
  })
})
