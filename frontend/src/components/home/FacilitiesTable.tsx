import { Link } from '@tanstack/react-router'
import type { DealView, FacilityLendingView } from '../../api/client'
import { formatAmount } from '../../lib/format'
import { LOAN_STATUS } from '../../lib/labels'
import { StatusBadge } from '../StatusBadge'

export function FacilitiesTable({ facilities, deals }: { facilities: FacilityLendingView[]; deals: DealView[] }) {
  if (facilities.length === 0) {
    return (
      <p className="empty">
        FIXED のファシリティはまだない。融資案件の組成の稟議が承認されると、ここに出る。
      </p>
    )
  }
  const dealById = new Map(deals.map((d) => [d.id, d]))
  return (
    <div className="table-wrap">
      <table className="ledger">
        <thead>
          <tr>
            <th>#</th>
            <th>融資案件</th>
            <th>引き出せる期間</th>
            <th className="num">コミットメント額(円)</th>
            <th className="num">利用可能額(円)</th>
            <th>ローン</th>
            <th className="num">元本の残高(円)</th>
          </tr>
        </thead>
        <tbody>
          {facilities.map((f) => {
            const deal = dealById.get(f.dealId)
            return (
              <tr key={f.facilityId}>
                <td className="num">
                  <Link to="/facilities/$facilityId" params={{ facilityId: f.facilityId }}>
                    #{f.facilityId}
                  </Link>
                </td>
                <td>
                  <Link to="/deals/$dealId" params={{ dealId: f.dealId }}>
                    #{f.dealId}
                  </Link>{' '}
                  {deal && (
                    <span className="muted">
                      {deal.borrowerName}・{deal.purpose}
                    </span>
                  )}
                </td>
                <td className="num">
                  {f.startDate} 〜 {f.endDate}
                </td>
                <td className="num">{formatAmount(f.commitmentAmount)}</td>
                <td className="num">{formatAmount(f.availableAmount)}</td>
                <td>{f.loan ? <StatusBadge status={LOAN_STATUS[f.loan.status]} /> : <span className="muted">未実行</span>}</td>
                <td className="num">{f.loan ? formatAmount(f.loan.outstandingPrincipal) : '—'}</td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
