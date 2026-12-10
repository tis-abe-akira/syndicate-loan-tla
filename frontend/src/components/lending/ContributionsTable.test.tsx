import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ContributionView, DrawdownView } from '../../api/client'
import { problem, renderWithClient, stubFetch } from '../../test/render'
import { ContributionsTable } from './ContributionsTable'

function contribution(overrides: Partial<ContributionView> & Pick<ContributionView, 'organizationId' | 'organizationName'>): ContributionView {
  return {
    requestedAmount: 100_000,
    requestRevision: 1,
    answer: 'PENDING',
    answeredAmount: null,
    canDraft: true,
    ...overrides,
  }
}

function drawdown(contributions: ContributionView[]): DrawdownView {
  return {
    id: 30,
    amount: 600_000,
    annualInterestRate: 1.5,
    drawdownDate: '2026-12-15',
    termMonths: 3,
    repaymentMethod: 'EQUAL_INSTALLMENT',
    status: 'REQUESTED',
    executedAt: null,
    confirmedTotal: 100_000,
    contributions,
    approvals: [],
    schedule: [],
  }
}

const contributions = [
  contribution({ organizationId: 2, organizationName: 'リード銀行', answer: 'ACCEPTED', answeredAmount: 100_000, canDraft: false }),
  contribution({ organizationId: 3, organizationName: '出資銀行A', requestedAmount: 300_000, requestRevision: 2 }),
  contribution({ organizationId: 4, organizationName: '出資銀行B', requestedAmount: 200_000, canDraft: false }),
]

afterEach(() => vi.unstubAllGlobals())

describe('ContributionsTable', () => {
  it('行ごとに依頼額・版・回答・確定額と、起案できない理由を見せる', () => {
    stubFetch(() => ({ status: 500, body: {} }))
    renderWithClient(<ContributionsTable facilityId={20} drawdown={drawdown(contributions)} />)

    const rowA = screen.getByRole('row', { name: /出資銀行A/ })
    expect(within(rowA).getAllByRole('cell').map((cell) => cell.textContent)).toEqual(
      expect.arrayContaining(['300,000', '2', '未回答', '—', 'できる']),
    )
    expect(screen.getByRole('row', { name: /リード銀行/ })).toHaveTextContent('回答は確定済み')
    expect(screen.getByRole('row', { name: /出資銀行B/ })).toHaveTextContent('今の版への稟議が判断待ち')
    expect(screen.getByRole('cell', { name: '確定した拠出額の合計' })).toHaveTextContent('100,000')
  })

  it('応諾なら、この行に出ている版と依頼額を添えて起案する', async () => {
    const user = userEvent.setup()
    const sent = stubFetch(() => ({ status: 500, body: {} }))
    renderWithClient(<ContributionsTable facilityId={20} drawdown={drawdown(contributions)} />)

    expect(screen.getByRole('textbox', { name: '出資銀行A の拠出額' })).toBeDisabled()
    await user.click(screen.getByRole('button', { name: '出資銀行A の回答を起案する(版 2)' }))

    expect(sent).toEqual([
      {
        method: 'POST',
        url: '/api/facilities/20/drawdowns/30/contributions/3/approvals',
        body: { answer: 'ACCEPTED', amount: 300_000, requestRevision: 2 },
      },
    ])
  })

  it('増額なら入れた額を、辞退なら 0 を送る', async () => {
    const user = userEvent.setup()
    const sent = stubFetch(() => ({ status: 500, body: {} }))
    renderWithClient(<ContributionsTable facilityId={20} drawdown={drawdown(contributions)} />)

    const button = screen.getByRole('button', { name: '出資銀行A の回答を起案する(版 2)' })
    await user.selectOptions(screen.getByRole('combobox', { name: '出資銀行A の回答' }), '増額')
    expect(button).toBeDisabled()
    await user.type(screen.getByRole('textbox', { name: '出資銀行A の拠出額' }), '350000')
    await user.click(button)

    await user.selectOptions(screen.getByRole('combobox', { name: '出資銀行A の回答' }), '辞退')
    await user.click(button)

    expect(sent.map((s) => s.body)).toEqual([
      { answer: 'INCREASED', amount: 350_000, requestRevision: 2 },
      { answer: 'DECLINED', amount: 0, requestRevision: 2 },
    ])
  })

  it('起案できない行も押せて、拒まれたら行の下に理由と F-4 の印を出す', async () => {
    const user = userEvent.setup()
    stubFetch(() => ({ status: 409, body: problem(409, 'APPROVAL_IN_PROGRESS', '今の依頼額への回答の稟議が進んでいる') }))
    renderWithClient(<ContributionsTable facilityId={20} drawdown={drawdown(contributions)} />)

    const button = screen.getByRole('button', { name: '出資銀行B の回答を起案する(版 1)' })
    expect(button).toBeEnabled()
    await user.click(button)

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('APPROVAL_IN_PROGRESS')
    expect(within(alert).getByRole('button', { name: /^F-4/ })).toBeInTheDocument()
  })
})
