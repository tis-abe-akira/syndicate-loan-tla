import { describe, expect, it } from 'vitest'
import type { DrawdownView, FacilityLendingView, ScheduleItemView } from '../api/client'
import { answerAmount, draftBlockReason, lenderRooms, lenderSeries, requestedDrawdown, respecifyTotals, rowState } from './lending'

function drawdown(overrides: Partial<DrawdownView> = {}): DrawdownView {
  return {
    id: 30,
    amount: 1,
    annualInterestRate: 1.5,
    drawdownDate: '2026-12-01',
    termMonths: 1,
    repaymentMethod: 'BULLET_PAYMENT',
    status: 'REQUESTED',
    executedAt: null,
    confirmedTotal: 2,
    contributions: [],
    approvals: [],
    schedule: [],
    ...overrides,
  }
}

function facility(overrides: Partial<FacilityLendingView> = {}): FacilityLendingView {
  return {
    facilityId: 20,
    dealId: 10,
    version: 5,
    startDate: '2026-12-01',
    endDate: '2027-12-01',
    today: '2026-12-10',
    commitmentAmount: 1_000_000,
    availableAmount: 400_000,
    facilityShares: [
      { organizationId: 3, organizationName: '出資銀行A', amount: 600_000 },
      { organizationId: 4, organizationName: '出資銀行B', amount: 400_000 },
    ],
    loan: null,
    drawdowns: [],
    ...overrides,
  }
}

describe('lenderRooms', () => {
  it('ローンがなければ、余地はファシリティの持分そのもの', () => {
    expect(lenderRooms(facility()).map((r) => [r.organizationId, r.loanShare, r.room])).toEqual([
      [3, 0, 600_000],
      [4, 0, 400_000],
    ])
  })

  it('余地はファシリティの持分 − ローンの持分', () => {
    const view = facility({
      loan: {
        id: 40,
        status: 'ACTIVE',
        outstandingPrincipal: 600_000,
        shares: [
          { organizationId: 3, organizationName: '出資銀行A', amount: 360_000 },
          { organizationId: 4, organizationName: '出資銀行B', amount: 240_000 },
        ],
      },
    })
    expect(lenderRooms(view).map((r) => r.room)).toEqual([240_000, 160_000])
  })
})

describe('requestedDrawdown', () => {
  it('依頼中のドローダウンだけを返す', () => {
    expect(requestedDrawdown(facility({ drawdowns: [drawdown({ id: 1, status: 'EXECUTED' })] }))).toBeNull()
    expect(
      requestedDrawdown(facility({ drawdowns: [drawdown({ id: 1, status: 'CANCELLED' }), drawdown({ id: 2 })] }))?.id,
    ).toBe(2)
  })
})

describe('answerAmount', () => {
  it('応諾は依頼額、辞退は 0、増額は入力した額', () => {
    expect(answerAmount('ACCEPTED', 450_000, null)).toBe(450_000)
    expect(answerAmount('DECLINED', 450_000, 999)).toBe(0)
    expect(answerAmount('INCREASED', 450_000, 500_000)).toBe(500_000)
    expect(answerAmount('INCREASED', 450_000, null)).toBeNull()
  })
})

describe('respecifyTotals', () => {
  // F-3 の反例: 引き出す額 1、乙は辞退(0)、甲は 2 に増額
  const excess = drawdown({
    amount: 1,
    contributions: [
      { organizationId: 3, organizationName: '甲', requestedAmount: 0, requestRevision: 1, answer: 'INCREASED', answeredAmount: 2, canDraft: false },
      { organizationId: 4, organizationName: '乙', requestedAmount: 1, requestRevision: 1, answer: 'DECLINED', answeredAmount: 0, canDraft: false },
    ],
  })

  it('甲を 1 に指定し直せば、乙の確定額 0 + 1 = 引き出す額', () => {
    expect(respecifyTotals(excess, new Map([[3, 1]]))).toEqual({ kept: 0, changed: 1, total: 1, amount: 1, matches: true })
  })

  it('甲を 2 のままにすると、合計が引き出す額を超える', () => {
    expect(respecifyTotals(excess, new Map([[3, 2]])).matches).toBe(false)
  })

  it('変えない参加金融機関は確定額で数える', () => {
    expect(respecifyTotals(excess, new Map([[4, 1]]))).toMatchObject({ kept: 2, changed: 1, total: 3, matches: false })
  })
})

describe('rowState', () => {
  const row = (overrides: Partial<ScheduleItemView>): ScheduleItemView => ({
    id: 50,
    installmentNo: 1,
    dueDate: '2027-01-10',
    principal: 300_000,
    interest: 900,
    paid: false,
    overdue: false,
    receivedOn: null,
    distributions: [],
    ...overrides,
  })

  it('入金済み・延滞はバックエンドの値、返済日の前後は今日と比べる', () => {
    expect(rowState(row({ paid: true }), '2027-01-10')).toBe('paid')
    expect(rowState(row({ overdue: true }), '2027-01-11')).toBe('overdue')
    expect(rowState(row({}), '2027-01-09')).toBe('upcoming')
    expect(rowState(row({}), '2027-01-10')).toBe('due')
  })
})

describe('draftBlockReason', () => {
  const c = {
    organizationId: 3,
    organizationName: '出資銀行A',
    requestedAmount: 450_000,
    requestRevision: 1,
    answer: 'PENDING' as const,
    answeredAmount: null,
    canDraft: true,
  }

  it('起案できるなら理由はない', () => {
    expect(draftBlockReason(c)).toBeNull()
  })

  it('未回答で起案できないのは、今の版への稟議が判断待ちだから', () => {
    expect(draftBlockReason({ ...c, canDraft: false })).toBe('今の版への稟議が判断待ち')
  })

  it('回答が確定していれば、確定済み', () => {
    expect(draftBlockReason({ ...c, answer: 'DECLINED', answeredAmount: 0, canDraft: false })).toBe('回答は確定済み')
  })
})

describe('lenderSeries', () => {
  it('ファシリティの持分の並びで色を決める', () => {
    expect([...lenderSeries(facility()).entries()]).toEqual([
      [3, 1],
      [4, 2],
    ])
  })
})
