import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { ApiProblem, UNREACHABLE } from '../lib/problem'
import { Rejection } from './Rejection'

describe('Rejection', () => {
  it('発見事項に結びつくコードなら、印を出し、押すと README から取った説明が開く', async () => {
    const user = userEvent.setup()
    render(
      <Rejection
        error={new ApiProblem({ status: 409, code: 'EARLIER_ROW_UNPAID', detail: '同じドローダウンの、返済日の古い行から順に記録する' })}
      />,
    )

    const alert = screen.getByRole('alert')
    expect(alert).toHaveTextContent('409')
    expect(alert).toHaveTextContent('EARLIER_ROW_UNPAID')
    expect(alert).toHaveTextContent('同じドローダウンの、返済日の古い行から順に記録する')

    const badge = within(alert).getByRole('button', { name: /^F-5/ })
    expect(badge).toHaveAttribute('aria-expanded', 'false')
    expect(screen.queryByRole('note')).toBeNull()

    await user.click(badge)

    expect(badge).toHaveAttribute('aria-expanded', 'true')
    const note = screen.getByRole('note', { name: 'F-5 の説明' })
    expect(note).toHaveTextContent('FixPayInOrder')
    expect(note).toHaveTextContent('Repayment_BugCompleted')

    await user.click(badge)
    expect(screen.queryByRole('note')).toBeNull()
  })

  it('発見事項に結びつかないコードなら、理由だけを出して印は出さない', () => {
    render(<Rejection error={new ApiProblem({ status: 409, code: 'DEAL_NOT_PREPARING', detail: '組成準備中ではない' })} />)

    const alert = screen.getByRole('alert')
    expect(alert).toHaveTextContent('DEAL_NOT_PREPARING')
    expect(alert).toHaveTextContent('組成準備中ではない')
    expect(within(alert).queryByRole('button')).toBeNull()
  })

  it('バックエンドに届かないときも、コードなしで理由を出す', () => {
    render(<Rejection error={new ApiProblem(UNREACHABLE)} />)

    expect(screen.getByRole('alert')).toHaveTextContent(UNREACHABLE.detail)
    expect(screen.queryByRole('button')).toBeNull()
  })

  it('拒まれていなければ何も出さない', () => {
    const { container } = render(<Rejection error={null} />)
    expect(container).toBeEmptyDOMElement()
  })
})
