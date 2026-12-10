import type { FacilityView } from '../../api/client'
import { formatAmount, formatShare, formatYen } from '../../lib/format'
import { FACILITY_STATUS } from '../../lib/labels'
import { StatusBadge } from '../StatusBadge'

/** 今のファシリティ(下書きか FIXED)の期間・コミットメント額・持分。 */
export function FacilitySummary({ facility }: { facility: FacilityView }) {
  return (
    <div className="stack">
      <dl className="kv">
        <div>
          <dt>状態</dt>
          <dd>
            <StatusBadge status={FACILITY_STATUS[facility.status]} />
          </dd>
        </div>
        <div>
          <dt>引き出せる期間</dt>
          <dd>
            {facility.startDate} 〜 {facility.endDate}
          </dd>
        </div>
        <div>
          <dt>コミットメント額</dt>
          <dd>{formatYen(facility.commitmentAmount)}</dd>
        </div>
      </dl>
      <table className="ledger">
        <thead>
          <tr>
            <th>組織</th>
            <th className="num">持分(円)</th>
            <th className="num">割合</th>
          </tr>
        </thead>
        <tbody>
          {facility.shares.map((s) => (
            <tr key={s.organizationId}>
              <td>{s.organizationName}</td>
              <td className="num">{formatAmount(s.amount)}</td>
              <td className="num">{facility.commitmentAmount > 0 ? formatShare(s.amount / facility.commitmentAmount) : '—'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
