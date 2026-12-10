import { useState } from 'react'
import { api, type DrawdownView, type PaymentRequest, type ScheduleItemView } from '../../api/client'
import { useFacilityMutation } from '../../api/queries'
import { formatAmount, formatDateTime, formatRate } from '../../lib/format'
import { rowState, type RowState } from '../../lib/lending'
import { REPAYMENT_METHOD, type StatusLabel } from '../../lib/labels'
import { Rejection } from '../Rejection'
import { StatusBadge } from '../StatusBadge'

const ROW_STATE: Record<RowState, StatusLabel> = {
  paid: { label: '入金済み', tone: 'good' },
  overdue: { label: '延滞', tone: 'bad' },
  due: { label: '返済日が来た', tone: 'progress' },
  upcoming: { label: '返済日前', tone: 'muted' },
}

/**
 * 返済予定表の 1 行と、その行の入金の記録(UC-019)。入金日は今日、入金額は行の元本と利息の合計で送る。
 * 返済日前の行は押せない。古い行が未入金のまま新しい行を押すと、バックエンドが EARLIER_ROW_UNPAID(F-5)で拒む。
 */
function ScheduleRow({ facilityId, item, today }: { facilityId: number; item: ScheduleItemView; today: string }) {
  const [open, setOpen] = useState(false)
  const pay = useFacilityMutation((body: PaymentRequest) => api.recordPayment(facilityId, item.id, body))
  const state = rowState(item, today)
  const total = item.principal + item.interest
  return (
    <>
      <tr>
        <td className="num">{item.installmentNo}</td>
        <td className="num">{item.dueDate}</td>
        <td className="num">{formatAmount(item.principal)}</td>
        <td className="num">{formatAmount(item.interest)}</td>
        <td className="num">{formatAmount(total)}</td>
        <td>
          <StatusBadge status={ROW_STATE[state]} />
        </td>
        <td className="num">{item.receivedOn ?? '—'}</td>
        <td className="actions">
          {state === 'paid' ? (
            <button
              type="button"
              className="btn btn-small"
              aria-expanded={open}
              aria-label={`第 ${item.installmentNo} 回の配分`}
              onClick={() => setOpen((o) => !o)}
            >
              配分 {open ? '▴' : '▾'}
            </button>
          ) : state === 'upcoming' ? (
            <span className="reason">返済日前(繰上返済は扱わない)</span>
          ) : (
            <button
              type="button"
              className="btn btn-small btn-primary"
              disabled={pay.isPending}
              aria-busy={pay.isPending}
              aria-label={`第 ${item.installmentNo} 回の入金を記録`}
              title={`入金日 ${today}、入金額 ${formatAmount(total)} 円`}
              onClick={() => pay.mutate({ receivedOn: today, amount: total })}
            >
              {pay.isPending && <span className="spinner" aria-hidden />}
              入金を記録
            </button>
          )}
        </td>
      </tr>
      {pay.error && (
        <tr className="row-detail">
          <td colSpan={8}>
            <Rejection error={pay.error} />
          </td>
        </tr>
      )}
      {open && (
        <tr className="row-detail">
          <td colSpan={8}>
            <table className="ledger" aria-label={`第 ${item.installmentNo} 回の配分`}>
              <thead>
                <tr>
                  <th>参加金融機関(ローンの持分で按分)</th>
                  <th className="num">元本(円)</th>
                  <th className="num">利息(円)</th>
                </tr>
              </thead>
              <tbody>
                {item.distributions.map((d) => (
                  <tr key={d.organizationId}>
                    <td>{d.organizationName}</td>
                    <td className="num">{formatAmount(d.principal)}</td>
                    <td className="num">{formatAmount(d.interest)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </td>
        </tr>
      )}
    </>
  )
}

/** 実行したドローダウン 1 つの返済予定表。 */
export function RepaymentSchedule({ facilityId, drawdown, today }: { facilityId: number; drawdown: DrawdownView; today: string }) {
  const principal = drawdown.schedule.reduce((sum, i) => sum + i.principal, 0)
  const interest = drawdown.schedule.reduce((sum, i) => sum + i.interest, 0)
  return (
    <div className="stack">
      <div className="section-head">
        <h3>
          ドローダウン #{drawdown.id}・{formatAmount(drawdown.amount)} 円
        </h3>
        <span className="aside">
          実行 {drawdown.executedAt ? formatDateTime(drawdown.executedAt) : '—'}・{REPAYMENT_METHOD[drawdown.repaymentMethod]}・
          {drawdown.termMonths} 回・年利 {formatRate(drawdown.annualInterestRate)}
        </span>
      </div>
      <div className="table-wrap">
        <table className="ledger">
          <thead>
            <tr>
              <th className="num">回</th>
              <th className="num">返済日</th>
              <th className="num">元本(円)</th>
              <th className="num">利息(円)</th>
              <th className="num">合計(円)</th>
              <th>状態</th>
              <th className="num">入金日</th>
              <th>入金(借り手から)</th>
            </tr>
          </thead>
          <tbody>
            {drawdown.schedule.map((item) => (
              <ScheduleRow key={item.id} facilityId={facilityId} item={item} today={today} />
            ))}
          </tbody>
          <tfoot>
            <tr>
              <td colSpan={2}>合計</td>
              <td className="num">{formatAmount(principal)}</td>
              <td className="num">{formatAmount(interest)}</td>
              <td className="num">{formatAmount(principal + interest)}</td>
              <td colSpan={3} />
            </tr>
          </tfoot>
        </table>
      </div>
    </div>
  )
}
