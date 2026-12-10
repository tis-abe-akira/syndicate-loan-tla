import { api, type DealView, type Decision, type FormationApprovalView } from '../../api/client'
import { useDealMutation } from '../../api/queries'
import { FINDINGS } from '../../lib/findings'
import { formatDateTime } from '../../lib/format'
import { DEAL_STATUS, FORMATION_APPROVAL_STATUS } from '../../lib/labels'
import { Action } from '../Action'
import { FindingBadge } from '../FindingBadge'
import { Rejection } from '../Rejection'
import { StatusBadge } from '../StatusBadge'

const DECISIONS: { decision: Decision; label: string }[] = [
  { decision: 'APPROVE', label: '承認' },
  { decision: 'REJECT', label: '否決' },
  { decision: 'REMAND', label: '差し戻し' },
]

/** 判断待ちの組成の稟議を、決裁者として決める。 */
function DecideButtons({ dealId, approval }: { dealId: number; approval: FormationApprovalView }) {
  const decide = useDealMutation((decision: Decision) => api.decideFormationApproval(dealId, approval.id, { decision }))
  return (
    <div className="stack">
      <div className="row">
        {DECISIONS.map(({ decision, label }) => (
          <button
            key={decision}
            type="button"
            className="btn btn-small"
            disabled={decide.isPending}
            aria-label={`組成の稟議 #${approval.id} を${label}`}
            aria-busy={decide.isPending && decide.variables === decision}
            onClick={() => decide.mutate(decision)}
          >
            {decide.isPending && decide.variables === decision && <span className="spinner" aria-hidden />}
            {label}
          </button>
        ))}
      </div>
      <Rejection error={decide.error} />
    </div>
  )
}

/** 組成の稟議の起案と、その履歴。謝絶で無効になった稟議には F-2 の印を添える。 */
export function FormationApprovals({ deal }: { deal: DealView }) {
  const submit = useDealMutation(() => api.submitFormationApproval(deal.id))
  const reason =
    deal.status !== 'PREPARING'
      ? `起案できるのは組成準備中だけ(今は${DEAL_STATUS[deal.status].label})`
      : deal.facility === null
        ? '先にファシリティを組成する'
        : null
  return (
    <div className="stack">
      <Action
        variant="primary"
        label="組成の稟議を起案する"
        onRun={() => submit.mutate()}
        pending={submit.isPending}
        disabledReason={reason}
        error={submit.error}
      />
      <p className="hint">起案すると融資案件は組成中になり、参加の回答はもう変えられない(F-1 の修正)。起案のときに、持分を今の応諾額で検証し直す。</p>
      {deal.approvals.length === 0 ? (
        <p className="empty">組成の稟議はまだない。</p>
      ) : (
        <table className="ledger">
          <thead>
            <tr>
              <th>#</th>
              <th>状態</th>
              <th>起案</th>
              <th>決裁</th>
              <th>決める(決裁者として)</th>
            </tr>
          </thead>
          <tbody>
            {[...deal.approvals].reverse().map((a) => (
              <tr key={a.id}>
                <td className="num">{a.id}</td>
                <td>
                  <StatusBadge status={FORMATION_APPROVAL_STATUS[a.status]} />
                </td>
                <td className="num">{formatDateTime(a.submittedAt)}</td>
                <td className="num">{a.decidedAt ? formatDateTime(a.decidedAt) : '—'}</td>
                <td>
                  {a.status === 'IN_REVIEW' ? (
                    <DecideButtons dealId={deal.id} approval={a} />
                  ) : a.status === 'VOID' ? (
                    <div className="stack stack-start stack-tight">
                      <span className="reason">謝絶で無効になった。後から承認しても FIXED にならない。</span>
                      <FindingBadge finding={FINDINGS['F-2']} />
                    </div>
                  ) : null}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  )
}
