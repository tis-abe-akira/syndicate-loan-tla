import { Link } from '@tanstack/react-router'
import type { DealView } from '../../api/client'
import { formatAmount } from '../../lib/format'
import { DEAL_STATUS } from '../../lib/labels'
import { StatusBadge } from '../StatusBadge'

export function DealsTable({ deals }: { deals: DealView[] }) {
  if (deals.length === 0) {
    return <p className="empty">融資案件はまだない。下の「融資案件を作る」から作る。</p>
  }
  return (
    <div className="table-wrap">
      <table className="ledger">
        <thead>
          <tr>
            <th>#</th>
            <th>借り手</th>
            <th>リード銀行</th>
            <th>目的</th>
            <th>状態</th>
            <th className="num">応諾 / 出資者</th>
            <th className="num">コミットメント額(円)</th>
          </tr>
        </thead>
        <tbody>
          {deals.map((deal) => {
            const investors = deal.participants.filter((p) => p.role === 'INVESTOR')
            const accepted = investors.filter((p) => p.status === 'ACCEPTED').length
            return (
              <tr key={deal.id}>
                <td className="num">
                  <Link to="/deals/$dealId" params={{ dealId: deal.id }}>
                    #{deal.id}
                  </Link>
                </td>
                <td>{deal.borrowerName}</td>
                <td>{deal.leadName}</td>
                <td>
                  <Link to="/deals/$dealId" params={{ dealId: deal.id }}>
                    {deal.purpose}
                  </Link>
                </td>
                <td>
                  <StatusBadge status={DEAL_STATUS[deal.status]} />
                </td>
                <td className="num">
                  {accepted} / {investors.length}
                </td>
                <td className="num">{deal.facility ? formatAmount(deal.facility.commitmentAmount) : '—'}</td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
