import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { DealView } from '../../api/client'
import { keys } from '../../api/queries'
import { problem, renderWithClient, stubFetch } from '../../test/render'
import { FacilityEditor } from './FacilityEditor'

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
      { organizationId: 2, organizationName: 'リード銀行', role: 'LEAD_ARRANGER', status: 'ACCEPTED', commitmentAmount: null },
      { organizationId: 3, organizationName: '出資銀行A', role: 'INVESTOR', status: 'ACCEPTED', commitmentAmount: 600_000 },
      { organizationId: 4, organizationName: '出資銀行B', role: 'INVESTOR', status: 'ACCEPTED', commitmentAmount: 400_000 },
      { organizationId: 5, organizationName: '出資銀行C', role: 'INVESTOR', status: 'INVITED', commitmentAmount: null },
    ],
    facility: null,
    approvals: [],
    ...overrides,
  }
}

afterEach(() => vi.unstubAllGlobals())

describe('FacilityEditor', () => {
  it('リード銀行と応諾した出資者を行にし、入れた持分の合計をコミットメント額として見せる', async () => {
    const user = userEvent.setup()
    stubFetch(() => ({ status: 500, body: {} }))
    renderWithClient(<FacilityEditor deal={deal()} today="2026-12-10" />)

    expect(screen.getAllByRole('textbox').map((input) => input.getAttribute('aria-label'))).toEqual([
      'リード銀行 の持分',
      '出資銀行A の持分',
      '出資銀行B の持分',
    ])
    const commitment = screen.getByRole('cell', { name: 'コミットメント額' })
    expect(commitment).toHaveTextContent('0 円')

    await user.type(screen.getByRole('textbox', { name: 'リード銀行 の持分' }), '200000')
    expect(commitment).toHaveTextContent('200,000 円')
    await user.type(screen.getByRole('textbox', { name: '出資銀行A の持分' }), '600000')
    await user.type(screen.getByRole('textbox', { name: '出資銀行B の持分' }), '450000')
    expect(commitment).toHaveTextContent('1,250,000 円')

    // 応諾額を超えた行には注意を出すが、送るのは止めない(判断はバックエンドの F-1 のガード)。
    expect(screen.getByRole('textbox', { name: '出資銀行B の持分' })).toHaveAttribute('aria-invalid', 'true')
    expect(screen.getAllByText('応諾額を超えている')).toHaveLength(1)
    expect(screen.getByRole('button', { name: '組成する' })).toBeEnabled()
  })

  it('期間と持分を送り、拒まれたら理由と発見事項の印を出す', async () => {
    const user = userEvent.setup()
    const sent = stubFetch(() => ({ status: 422, body: problem(422, 'SHARES_NOT_BACKED', '出資者の持分が応諾額を超えるか、応諾していない') }))
    renderWithClient(<FacilityEditor deal={deal()} today="2026-12-10" />)

    await user.type(screen.getByRole('textbox', { name: 'リード銀行 の持分' }), '200000')
    await user.type(screen.getByRole('textbox', { name: '出資銀行A の持分' }), '600000')
    await user.type(screen.getByRole('textbox', { name: '出資銀行B の持分' }), '450000')
    await user.click(screen.getByRole('button', { name: '組成する' }))

    const alert = await screen.findByRole('alert')
    expect(sent).toEqual([
      {
        method: 'PUT',
        url: '/api/deals/10/facility',
        body: {
          startDate: '2026-12-10',
          endDate: '2027-12-10',
          shares: [
            { organizationId: 2, amount: 200_000 },
            { organizationId: 3, amount: 600_000 },
            { organizationId: 4, amount: 450_000 },
          ],
        },
      },
    ])
    expect(alert).toHaveTextContent('SHARES_NOT_BACKED')
    expect(within(alert).getByRole('button', { name: /^F-1/ })).toBeInTheDocument()
  })

  it('受け入れられたら、応答の融資案件をそのままキャッシュに書く', async () => {
    const user = userEvent.setup()
    const formed = deal({
      version: 4,
      facility: {
        id: 20,
        startDate: '2026-12-10',
        endDate: '2027-12-10',
        status: 'DRAFT',
        commitmentAmount: 200_000,
        shares: [{ organizationId: 2, organizationName: 'リード銀行', amount: 200_000 }],
      },
    })
    stubFetch(() => ({ status: 200, body: formed }))
    const { client } = renderWithClient(<FacilityEditor deal={deal()} today="2026-12-10" />)

    await user.type(screen.getByRole('textbox', { name: 'リード銀行 の持分' }), '200000')
    await user.click(screen.getByRole('button', { name: '組成する' }))

    await waitFor(() => expect(client.getQueryData(keys.deal(10))).toEqual(formed))
  })

  it('持分が数でないときや期間が空のときは押せず、その理由を横に出す', async () => {
    const user = userEvent.setup()
    stubFetch(() => ({ status: 500, body: {} }))
    renderWithClient(<FacilityEditor deal={deal()} today="2026-12-10" />)

    await user.type(screen.getByRole('textbox', { name: '出資銀行A の持分' }), '六十万')
    const button = screen.getByRole('button', { name: '組成する' })
    expect(button).toBeDisabled()
    expect(button).toHaveAccessibleDescription('出資銀行A の持分を 0 以上の整数にする')

    await user.clear(screen.getByRole('textbox', { name: '出資銀行A の持分' }))
    expect(button).toBeEnabled()

    await user.clear(screen.getByLabelText('終わり'))
    expect(button).toBeDisabled()
    expect(button).toHaveAccessibleDescription('引き出せる期間の始まりと終わりを入れる')
  })

  it('今のファシリティがあれば、その値から始めて「修正する」にする', () => {
    stubFetch(() => ({ status: 500, body: {} }))
    renderWithClient(
      <FacilityEditor
        deal={deal({
          facility: {
            id: 20,
            startDate: '2026-12-01',
            endDate: '2027-06-01',
            status: 'DRAFT',
            commitmentAmount: 800_000,
            shares: [
              { organizationId: 2, organizationName: 'リード銀行', amount: 300_000 },
              { organizationId: 3, organizationName: '出資銀行A', amount: 500_000 },
            ],
          },
        })}
        today="2026-12-10"
      />,
    )

    expect(screen.getByRole('textbox', { name: '出資銀行A の持分' })).toHaveValue('500000')
    expect(screen.getByRole('cell', { name: 'コミットメント額' })).toHaveTextContent('800,000 円')
    expect(screen.getByRole('button', { name: '修正する' })).toBeEnabled()
  })
})
