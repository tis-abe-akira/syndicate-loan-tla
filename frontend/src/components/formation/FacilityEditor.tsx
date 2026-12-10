import { useState, type FormEvent } from 'react'
import { api, type DealView, type FormFacilityRequest } from '../../api/client'
import { useDealMutation } from '../../api/queries'
import { checkDraft, facilityRequest, initialFacilityDraft, type FacilityDraft } from '../../lib/facilityDraft'
import { formatAmount, formatYen, parseAmount } from '../../lib/format'
import { PARTICIPANT_ROLE } from '../../lib/labels'
import { ActionButton } from '../Action'
import { Rejection } from '../Rejection'

/**
 * ファシリティの組成・修正(UC-015)。引き出せる期間と、リード銀行・応諾した出資者の持分を入れる。
 * コミットメント額は持分の合計。応諾額を超える持分は注意を出すが、送るかどうかの判断はバックエンドに任せる。
 */
export function FacilityEditor({ deal, today }: { deal: DealView; today: string }) {
  const [draft, setDraft] = useState<FacilityDraft>(() => initialFacilityDraft(deal, today))
  const save = useDealMutation((body: FormFacilityRequest) => api.formFacility(deal.id, body))
  const check = checkDraft(draft)

  const setAmount = (organizationId: number, amount: string) =>
    setDraft((d) => ({ ...d, shares: d.shares.map((r) => (r.organizationId === organizationId ? { ...r, amount } : r)) }))

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (check.blocked === null) save.mutate(facilityRequest(draft))
  }

  return (
    <form className="form" onSubmit={submit} aria-label="ファシリティを組成する">
      <div className="fields">
        <label className="field">
          引き出せる期間の始まり
          <input type="date" value={draft.startDate} onChange={(e) => setDraft((d) => ({ ...d, startDate: e.target.value }))} />
        </label>
        <label className="field">
          終わり
          <input type="date" value={draft.endDate} onChange={(e) => setDraft((d) => ({ ...d, endDate: e.target.value }))} />
        </label>
      </div>
      <table className="ledger">
        <thead>
          <tr>
            <th>組織</th>
            <th>役割</th>
            <th className="num">応諾額(円)</th>
            <th className="num">持分(円)</th>
          </tr>
        </thead>
        <tbody>
          {draft.shares.map((row) => {
            const over = check.overCommitment.includes(row.organizationId)
            const unreadable = row.amount.trim() !== '' && parseAmount(row.amount) === null
            return (
              <tr key={row.organizationId}>
                <td>{row.organizationName}</td>
                <td>{PARTICIPANT_ROLE[row.role]}</td>
                <td className="num">{row.commitmentAmount === null ? '—' : formatAmount(row.commitmentAmount)}</td>
                <td className="num">
                  <input
                    inputMode="numeric"
                    aria-label={`${row.organizationName} の持分`}
                    value={row.amount}
                    placeholder="0"
                    size={14}
                    aria-invalid={unreadable || over}
                    onChange={(e) => setAmount(row.organizationId, e.target.value)}
                  />
                  {over && <div className="warn">応諾額を超えている</div>}
                </td>
              </tr>
            )
          })}
        </tbody>
        <tfoot>
          <tr>
            <td colSpan={3}>コミットメント額(持分の合計)</td>
            <td className="num" aria-label="コミットメント額">
              {formatYen(check.commitment)}
            </td>
          </tr>
        </tfoot>
      </table>
      {draft.shares.length === 1 && (
        <p className="hint">応諾した出資者がいない。出資者が応諾すると、ここに行が増える(UC-015 A1)。</p>
      )}
      <div className="row">
        <ActionButton
          type="submit"
          variant="primary"
          label={deal.facility ? '修正する' : '組成する'}
          pending={save.isPending}
          disabledReason={check.blocked}
        />
      </div>
      <Rejection error={save.error} />
    </form>
  )
}
