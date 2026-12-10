import { useState, type FormEvent } from 'react'
import { api, type DrawdownView, type FacilityLendingView, type RequestDrawdownRequest } from '../../api/client'
import { useFacilityMutation } from '../../api/queries'
import { formatAmount, formatYen, parseAmount } from '../../lib/format'
import { lenderRooms, requestedDrawdown } from '../../lib/lending'
import { REPAYMENT_METHOD } from '../../lib/labels'
import { ActionButton } from '../Action'
import { Rejection } from '../Rejection'

type Method = DrawdownView['repaymentMethod']

const RATE = /^\d{1,3}(\.\d{1,6})?$/
const TERM = /^\d{1,3}$/

/**
 * ドローダウンの依頼(UC-016)。依頼額は、既定ではバックエンドがファシリティの持分で按分する。
 * 担当者が参加金融機関ごとに指定することもできる(A6)。
 */
export function DrawdownRequestForm({ view }: { view: FacilityLendingView }) {
  const [amount, setAmount] = useState('')
  const [date, setDate] = useState(view.today)
  const [rate, setRate] = useState('1.5')
  const [term, setTerm] = useState('3')
  const [method, setMethod] = useState<Method>('BULLET_PAYMENT')
  const [explicit, setExplicit] = useState(false)
  const [split, setSplit] = useState<Record<number, string>>({})
  const request = useFacilityMutation((body: RequestDrawdownRequest) => api.requestDrawdown(view.facilityId, body))

  const current = requestedDrawdown(view)
  const parsedAmount = parseAmount(amount)
  const splitAmounts = view.facilityShares.map((s) => {
    const raw = split[s.organizationId] ?? ''
    return { organizationId: s.organizationId, amount: raw.trim() === '' ? 0 : parseAmount(raw) }
  })
  const splitTotal = splitAmounts.reduce((sum, s) => sum + (s.amount ?? 0), 0)
  const reason =
    current !== null
      ? `依頼中のドローダウン #${current.id} がある。実行か取消の後に依頼する(BR-007)`
      : parsedAmount === null
        ? '引き出す額を整数で入れる'
        : date === ''
          ? '実行日を入れる'
          : !RATE.test(rate)
            ? '年利を数で入れる(例: 1.5)'
            : !TERM.test(term)
              ? '返済回数を整数で入れる'
              : explicit && splitAmounts.some((s) => s.amount === null)
                ? '依頼額を 0 以上の整数で入れる'
                : null

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (reason !== null || parsedAmount === null) return
    request.mutate(
      {
        amount: parsedAmount,
        annualInterestRate: Number(rate),
        drawdownDate: date,
        termMonths: Number(term),
        repaymentMethod: method,
        requested: explicit ? splitAmounts.map((s) => ({ organizationId: s.organizationId, amount: s.amount ?? 0 })) : undefined,
      },
      { onSuccess: () => setAmount('') },
    )
  }

  const rooms = new Map(lenderRooms(view).map((r) => [r.organizationId, r.room]))
  return (
    <form className="form" onSubmit={submit} aria-label="ドローダウンを依頼する">
      <div className="fields">
        <label className="field">
          引き出す額(円)
          <input inputMode="numeric" value={amount} onChange={(e) => setAmount(e.target.value)} size={14} placeholder={formatAmount(view.availableAmount)} />
        </label>
        <label className="field">
          実行日
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </label>
        <label className="field">
          年利(%)
          <input inputMode="decimal" value={rate} onChange={(e) => setRate(e.target.value)} size={6} />
        </label>
        <label className="field">
          返済回数(月)
          <input inputMode="numeric" value={term} onChange={(e) => setTerm(e.target.value)} size={4} />
        </label>
        <label className="field">
          返済方法
          <select value={method} onChange={(e) => setMethod(e.target.value as Method)}>
            {(Object.keys(REPAYMENT_METHOD) as Method[]).map((m) => (
              <option key={m} value={m}>
                {REPAYMENT_METHOD[m]}
              </option>
            ))}
          </select>
        </label>
      </div>
      <p className="hint">利用可能額 {formatYen(view.availableAmount)}。実行日は今日以降で、引き出せる期間 {view.startDate} 〜 {view.endDate} の中。</p>

      <fieldset className="stack plain-fieldset">
        <legend className="small muted">依頼額の分け方</legend>
        <label className="row small">
          <input type="radio" name="split" checked={!explicit} onChange={() => setExplicit(false)} />
          ファシリティの持分で按分する(バックエンドが最大剰余方式で計算)
        </label>
        <label className="row small">
          <input type="radio" name="split" checked={explicit} onChange={() => setExplicit(true)} />
          参加金融機関ごとに指定する(UC-016 A6)
        </label>
      </fieldset>
      {explicit && (
        <table className="ledger">
          <thead>
            <tr>
              <th>参加金融機関</th>
              <th className="num">余地(円)</th>
              <th className="num">依頼額(円)</th>
            </tr>
          </thead>
          <tbody>
            {view.facilityShares.map((s) => (
              <tr key={s.organizationId}>
                <td>{s.organizationName}</td>
                <td className="num">{formatAmount(rooms.get(s.organizationId) ?? 0)}</td>
                <td className="num">
                  <input
                    inputMode="numeric"
                    aria-label={`${s.organizationName} の依頼額`}
                    value={split[s.organizationId] ?? ''}
                    placeholder="0"
                    size={12}
                    onChange={(e) => setSplit((m) => ({ ...m, [s.organizationId]: e.target.value }))}
                  />
                </td>
              </tr>
            ))}
          </tbody>
          <tfoot>
            <tr>
              <td colSpan={2}>依頼額の合計</td>
              <td className="num">
                {formatAmount(splitTotal)}
                {parsedAmount !== null && (
                  <div className={splitTotal === parsedAmount ? 'ok' : 'warn'}>
                    {splitTotal === parsedAmount ? '引き出す額と一致' : `引き出す額 ${formatAmount(parsedAmount)} と違う`}
                  </div>
                )}
              </td>
            </tr>
          </tfoot>
        </table>
      )}
      <div className="row">
        <ActionButton type="submit" variant="primary" label="依頼する" pending={request.isPending} disabledReason={reason} />
      </div>
      <Rejection error={request.error} />
    </form>
  )
}
