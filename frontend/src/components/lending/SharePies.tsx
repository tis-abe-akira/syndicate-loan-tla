import type { FacilityLendingView, ShareView } from '../../api/client'
import { formatAmount, formatShare, formatYen } from '../../lib/format'
import { lenderRooms, lenderSeries } from '../../lib/lending'

/** 色は検証済みの 6 色を順に割り当て、回さない。7 社目からは「その他」の色。 */
export function seriesClass(series: number | undefined): string {
  return series !== undefined && series <= 6 ? `series-${series}` : 'series-other'
}

/** 1 つのシェアパイ: 細い帯(合計に対する各社の割合)と、各社の名前・金額・割合の行。 */
function Pie({
  title,
  shares,
  total,
  series,
  empty,
}: {
  title: string
  shares: ShareView[]
  total: number
  series: Map<number, number>
  empty: string
}) {
  const visible = shares.filter((s) => s.amount > 0)
  return (
    <div className="stack">
      <div className="section-head">
        <h3>{title}</h3>
        <span className="num">{formatYen(total)}</span>
      </div>
      {total === 0 ? (
        <>
          <div className="segbar" aria-hidden />
          <p className="hint">{empty}</p>
        </>
      ) : (
        <div className="segbar" role="img" aria-label={`${title}: ${visible.map((s) => `${s.organizationName} ${formatShare(s.amount / total)}`).join('、')}`}>
          {visible.map((s) => (
            <span
              key={s.organizationId}
              className={seriesClass(series.get(s.organizationId))}
              style={{ width: `${(s.amount / total) * 100}%` }}
              title={`${s.organizationName} ${formatYen(s.amount)}(${formatShare(s.amount / total)})`}
            />
          ))}
        </div>
      )}
      <table className="ledger">
        <tbody>
          {shares.map((s) => (
            <tr key={s.organizationId}>
              <td>
                <span className="row">
                  <span className={`swatch ${seriesClass(series.get(s.organizationId))}`} aria-hidden />
                  {s.organizationName}
                </span>
              </td>
              <td className="num">{formatAmount(s.amount)}</td>
              <td className="num muted">{total > 0 ? formatShare(s.amount / total) : '—'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/**
 * ファシリティのシェアパイとローンのシェアパイを並べ、参加金融機関ごとの拠出の余地(持分 − ローン)を出す。
 * 余地はローンの持分を持分の上限と比べるメーター(Inv_LoanWithinFacility)。
 */
export function SharePies({ view }: { view: FacilityLendingView }) {
  const series = lenderSeries(view)
  const rooms = lenderRooms(view)
  return (
    <div className="stack">
      <div className="grid-2">
        <Pie
          title="ファシリティのシェアパイ"
          shares={view.facilityShares}
          total={view.commitmentAmount}
          series={series}
          empty="持分がない"
        />
        <Pie
          title="ローンのシェアパイ"
          shares={view.loan?.shares ?? view.facilityShares.map((s) => ({ ...s, amount: 0 }))}
          total={view.loan?.outstandingPrincipal ?? 0}
          series={series}
          empty={view.loan ? '元本の残高は 0(完済)' : 'まだ実行していない。ローンは初回の実行でできる。'}
        />
      </div>
      <div className="subsection">
        <h3>拠出の余地(ファシリティの持分 − ローンの持分)</h3>
        <table className="ledger">
          <thead>
            <tr>
              <th>参加金融機関</th>
              <th className="num">持分(円)</th>
              <th className="num">ローン(円)</th>
              <th className="num">余地(円)</th>
              <th>使っている割合</th>
            </tr>
          </thead>
          <tbody>
            {rooms.map((r) => (
              <tr key={r.organizationId}>
                <td>
                  <span className="row">
                    <span className={`swatch ${seriesClass(series.get(r.organizationId))}`} aria-hidden />
                    {r.organizationName}
                  </span>
                </td>
                <td className="num">{formatAmount(r.facilityShare)}</td>
                <td className="num">{formatAmount(r.loanShare)}</td>
                <td className="num">{formatAmount(r.room)}</td>
                <td>
                  <div
                    className="meter"
                    role="meter"
                    aria-label={`${r.organizationName} が使っている割合`}
                    aria-valuemin={0}
                    aria-valuemax={r.facilityShare}
                    aria-valuenow={r.loanShare}
                    title={`${formatYen(r.loanShare)} / ${formatYen(r.facilityShare)}`}
                  >
                    <span
                      className={seriesClass(series.get(r.organizationId))}
                      style={{ width: `${r.facilityShare > 0 ? (r.loanShare / r.facilityShare) * 100 : 0}%` }}
                    />
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}
