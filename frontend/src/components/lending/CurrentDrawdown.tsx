import { api, type DrawdownView, type FacilityLendingView } from '../../api/client'
import { useFacilityMutation } from '../../api/queries'
import { formatDateWithWeekday, formatRate, formatYen } from '../../lib/format'
import { lenderSeries } from '../../lib/lending'
import { DRAWDOWN_STATUS, REPAYMENT_METHOD } from '../../lib/labels'
import { Action } from '../Action'
import { StatusBadge } from '../StatusBadge'
import { ContributionApprovals } from './ContributionApprovals'
import { ContributionsTable } from './ContributionsTable'
import { RespecifyForm } from './RespecifyForm'

/** 依頼中のドローダウン: 拠出と回答、回答の稟議、指定し直し、実行・取消。 */
export function CurrentDrawdown({ view, drawdown }: { view: FacilityLendingView; drawdown: DrawdownView }) {
  const execute = useFacilityMutation(() => api.execute(view.facilityId, drawdown.id))
  const cancel = useFacilityMutation(() => api.cancel(view.facilityId, drawdown.id))
  const busy = execute.isPending || cancel.isPending
  // 実行日と回答のそろい方は、このドローダウン自身の事実なので押せなくする。
  // 確定額の合計の食い違いは F-3 の修正のガードなので押せるままにし、拒否と印をバックエンドから見せる。
  const executeBlocked =
    view.today !== drawdown.drawdownDate
      ? `実行は実行日 ${drawdown.drawdownDate} の当日だけ(今日は ${view.today}。上の「今日」で動かす)`
      : drawdown.contributions.some((c) => c.answer === 'PENDING')
        ? '回答が確定していない参加金融機関がいる(UC-018 A1)'
        : null

  return (
    <div className="stack">
      <dl className="kv">
        <div>
          <dt>状態</dt>
          <dd>
            <StatusBadge status={DRAWDOWN_STATUS[drawdown.status]} />
          </dd>
        </div>
        <div>
          <dt>引き出す額</dt>
          <dd>{formatYen(drawdown.amount)}</dd>
        </div>
        <div>
          <dt>実行日</dt>
          <dd>{formatDateWithWeekday(drawdown.drawdownDate)}</dd>
        </div>
        <div>
          <dt>年利</dt>
          <dd>{formatRate(drawdown.annualInterestRate)}</dd>
        </div>
        <div>
          <dt>返済</dt>
          <dd>
            {REPAYMENT_METHOD[drawdown.repaymentMethod]}・{drawdown.termMonths} 回
          </dd>
        </div>
      </dl>

      <div className="subsection">
        <h3>拠出</h3>
        <ContributionsTable facilityId={view.facilityId} drawdown={drawdown} series={lenderSeries(view)} />
      </div>

      <div className="subsection">
        <h3>回答の稟議</h3>
        <ContributionApprovals facilityId={view.facilityId} approvals={drawdown.approvals} />
      </div>

      <div className="subsection">
        <h3>依頼額の指定し直し</h3>
        <RespecifyForm key={drawdown.contributions.map((c) => c.requestRevision).join('-')} facilityId={view.facilityId} drawdown={drawdown} />
      </div>

      <div className="subsection">
        <h3>実行・取消</h3>
        <div className="grid-2">
          <Action
            variant="primary"
            label="実行する"
            onRun={() => execute.mutate()}
            pending={execute.isPending}
            disabledReason={executeBlocked ?? (busy && !execute.isPending ? '処理中' : null)}
            error={execute.error}
          />
          <Action
            variant="danger"
            label="取り消す"
            onRun={() => cancel.mutate()}
            pending={cancel.isPending}
            disabledReason={busy && !cancel.isPending ? '処理中' : null}
            error={cancel.error}
          />
        </div>
        <p className="hint">実行は、全員の回答が確定し、確定額の合計が引き出す額に等しいときだけ(UC-018 BR-001)。取消は実行前ならいつでも。</p>
      </div>
    </div>
  )
}
