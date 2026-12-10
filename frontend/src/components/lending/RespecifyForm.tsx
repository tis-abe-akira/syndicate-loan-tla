import { useState, type FormEvent } from 'react'
import { api, type DrawdownView, type RespecifyRequest } from '../../api/client'
import { useFacilityMutation } from '../../api/queries'
import { FINDINGS } from '../../lib/findings'
import { formatAmount, parseAmount } from '../../lib/format'
import { respecifyTotals } from '../../lib/lending'
import { ActionButton } from '../Action'
import { FindingBadge } from '../FindingBadge'
import { Rejection } from '../Rejection'

/**
 * 依頼額の指定し直し(UC-018 A2、FixRespecify)。変える参加金融機関を選び、新しい依頼額を入れる。
 * 「変えない参加金融機関の確定額 + 新しい依頼額 = 引き出す額」を検算して見せるが、合わなくても送れる
 * (バックエンドが RESPECIFIED_TOTAL_MISMATCH で拒み、F-3 の印が出る)。
 */
export function RespecifyForm({ facilityId, drawdown }: { facilityId: number; drawdown: DrawdownView }) {
  const [changes, setChanges] = useState<Record<number, string>>({})
  const respecify = useFacilityMutation((body: RespecifyRequest) => api.respecify(facilityId, drawdown.id, body))

  const selected = Object.entries(changes).map(([id, raw]) => ({ organizationId: Number(id), amount: parseAmount(raw) }))
  const parsed = new Map(selected.filter((s) => s.amount !== null).map((s) => [s.organizationId, s.amount as number]))
  const totals = respecifyTotals(drawdown, parsed)
  const reason =
    selected.length === 0
      ? '指定し直す参加金融機関を選ぶ'
      : selected.some((s) => s.amount === null)
        ? '新しい依頼額を 0 以上の整数で入れる'
        : null

  const toggle = (organizationId: number, on: boolean, initial: number) =>
    setChanges((m) => {
      const next = { ...m }
      if (on) next[organizationId] = String(initial)
      else delete next[organizationId]
      return next
    })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (reason !== null) return
    respecify.mutate(
      { changes: [...parsed.entries()].map(([organizationId, amount]) => ({ organizationId, amount })) },
      { onSuccess: () => setChanges({}) },
    )
  }

  return (
    <form className="form" onSubmit={submit} aria-label="依頼額を指定し直す">
      <div className="row">
        <p className="hint">全員の回答が確定し、確定額の合計が引き出す額と違うときに使う(合計が超えたときも)。</p>
        <FindingBadge finding={FINDINGS['F-3']} />
      </div>
      <table className="ledger">
        <thead>
          <tr>
            <th>変える</th>
            <th>参加金融機関</th>
            <th className="num">確定額(円)</th>
            <th className="num">新しい依頼額(円)</th>
          </tr>
        </thead>
        <tbody>
          {drawdown.contributions.map((c) => {
            const on = c.organizationId in changes
            return (
              <tr key={c.organizationId}>
                <td>
                  <input
                    type="checkbox"
                    aria-label={`${c.organizationName} の依頼額を変える`}
                    checked={on}
                    onChange={(e) => toggle(c.organizationId, e.target.checked, c.answeredAmount ?? c.requestedAmount)}
                  />
                </td>
                <td>{c.organizationName}</td>
                <td className="num">{c.answeredAmount === null ? '未確定' : formatAmount(c.answeredAmount)}</td>
                <td className="num">
                  <input
                    inputMode="numeric"
                    aria-label={`${c.organizationName} の新しい依頼額`}
                    size={11}
                    disabled={!on}
                    value={changes[c.organizationId] ?? ''}
                    onChange={(e) => setChanges((m) => ({ ...m, [c.organizationId]: e.target.value }))}
                  />
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
      <p className={totals.matches ? 'ok' : 'warn'} aria-live="polite">
        変えない参加金融機関の確定額 {formatAmount(totals.kept)} + 新しい依頼額 {formatAmount(totals.changed)} ={' '}
        {formatAmount(totals.total)}
        {totals.matches ? '(引き出す額と一致)' : `(引き出す額 ${formatAmount(totals.amount)} と違う)`}
      </p>
      <div className="row">
        <ActionButton type="submit" label="指定し直す" pending={respecify.isPending} disabledReason={reason} />
      </div>
      <Rejection error={respecify.error} />
    </form>
  )
}
