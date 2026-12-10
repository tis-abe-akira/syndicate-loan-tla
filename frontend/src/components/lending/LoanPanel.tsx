import { api, type FacilityLendingView } from '../../api/client'
import { useFacilityMutation } from '../../api/queries'
import { FINDINGS } from '../../lib/findings'
import { formatYen } from '../../lib/format'
import { LOAN_STATUS } from '../../lib/labels'
import { Action } from '../Action'
import { FindingBadge } from '../FindingBadge'
import { StatusBadge } from '../StatusBadge'

/**
 * ローンの状態と遅延の判定(FR-017)。初回の入金前(DRAFT)でも、返済日を過ぎた未入金があれば延滞になる
 * (F-6 の修正で足した DRAFT → OVERDUE)。判定は日次の処理と同じで、何度押しても同じ結果になる。
 */
export function LoanPanel({ view }: { view: FacilityLendingView }) {
  const check = useFacilityMutation(() => api.overdueCheck(view.facilityId))
  if (view.loan === null) {
    return <p className="empty">ローンはまだない。最初のドローダウンを実行するとできる(初回入金前)。</p>
  }
  return (
    <div className="stack">
      <dl className="kv">
        <div>
          <dt>状態</dt>
          <dd>
            <StatusBadge status={LOAN_STATUS[view.loan.status]} />
          </dd>
        </div>
        <div>
          <dt>元本の残高</dt>
          <dd>{formatYen(view.loan.outstandingPrincipal)}</dd>
        </div>
      </dl>
      <p className="hint">初回入金前 → 返済中(初回の入金)、返済中・初回入金前 → 延滞(返済日を過ぎた未入金)、→ 完済(全行入金済み)。</p>
      <div className="row">
        <Action
          label="遅延を判定する"
          onRun={() => check.mutate()}
          pending={check.isPending}
          error={check.error}
        />
        <FindingBadge finding={FINDINGS['F-6']} />
      </div>
      {view.loan.status === 'COMPLETED' && (
        <div className="row">
          <span className="hint">完済は、元本の残高が 0 で、すべての行が入金済みのときだけ(古い行から順に記録するため)。</span>
          <FindingBadge finding={FINDINGS['F-5']} />
        </div>
      )}
    </div>
  )
}
