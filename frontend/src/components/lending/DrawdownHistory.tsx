import type { DrawdownView } from '../../api/client'
import { formatAmount, formatRate } from '../../lib/format'
import { DRAWDOWN_STATUS, REPAYMENT_METHOD } from '../../lib/labels'
import { StatusBadge } from '../StatusBadge'

/** このファシリティのドローダウンの履歴(依頼中・実行済み・取消)。 */
export function DrawdownHistory({ drawdowns }: { drawdowns: DrawdownView[] }) {
  if (drawdowns.length === 0) return <p className="empty">ドローダウンはまだない。</p>
  return (
    <div className="table-wrap">
      <table className="ledger">
        <thead>
          <tr>
            <th>#</th>
            <th className="num">引き出す額(円)</th>
            <th className="num">実行日</th>
            <th>返済</th>
            <th className="num">年利</th>
            <th>状態</th>
          </tr>
        </thead>
        <tbody>
          {[...drawdowns].reverse().map((d) => (
            <tr key={d.id}>
              <td className="num">{d.id}</td>
              <td className="num">{formatAmount(d.amount)}</td>
              <td className="num">{d.drawdownDate}</td>
              <td className="name">
                {REPAYMENT_METHOD[d.repaymentMethod]}・{d.termMonths} 回
              </td>
              <td className="num">{formatRate(d.annualInterestRate)}</td>
              <td>
                <StatusBadge status={DRAWDOWN_STATUS[d.status]} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
