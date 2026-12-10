import { api, type ContributionApprovalView, type Decision } from '../../api/client'
import { useFacilityMutation } from '../../api/queries'
import { formatAmount, formatDateTime } from '../../lib/format'
import { CONTRIBUTION_ANSWER, CONTRIBUTION_APPROVAL_STATUS } from '../../lib/labels'
import { Rejection } from '../Rejection'
import { StatusBadge } from '../StatusBadge'

const DECISIONS: { decision: Decision; label: string }[] = [
  { decision: 'APPROVE', label: '承認' },
  { decision: 'REJECT', label: '否決' },
  { decision: 'REMAND', label: '差し戻し' },
]

function ApprovalRow({ facilityId, approval: g }: { facilityId: number; approval: ContributionApprovalView }) {
  const decide = useFacilityMutation((decision: Decision) => api.decideContributionApproval(facilityId, g.id, { decision }))
  return (
    <>
      <tr>
        <td className="num">{g.id}</td>
        <td>{g.organizationName}</td>
        <td className="num">{g.requestRevision}</td>
        <td>
          {CONTRIBUTION_ANSWER[g.answer].label} <span className="num">{formatAmount(g.amount)}</span>
        </td>
        <td>
          <StatusBadge status={CONTRIBUTION_APPROVAL_STATUS[g.status]} />
        </td>
        <td>{g.status === 'IN_REVIEW' ? '—' : g.applied ? '確定させた' : <span className="muted">確定させていない</span>}</td>
        <td className="num">{g.decidedAt ? formatDateTime(g.decidedAt) : formatDateTime(g.submittedAt)}</td>
        <td className="actions">
          {g.status === 'IN_REVIEW' && (
            <div className="row">
              {DECISIONS.map(({ decision, label }) => (
                <button
                  key={decision}
                  type="button"
                  className="btn btn-small"
                  disabled={decide.isPending}
                  aria-busy={decide.isPending && decide.variables === decision}
                  aria-label={`#${g.id} ${g.organizationName} の回答を${label}`}
                  onClick={() => decide.mutate(decision)}
                >
                  {decide.isPending && decide.variables === decision && <span className="spinner" aria-hidden />}
                  {label}
                </button>
              ))}
            </div>
          )}
        </td>
      </tr>
      {decide.error && (
        <tr className="row-detail">
          <td colSpan={8}>
            <Rejection error={decide.error} />
          </td>
        </tr>
      )}
    </>
  )
}

/** 回答の稟議の一覧と、決裁者としての決裁。否決は辞退で確定し、差し戻しは同じ版で起案し直せる(F-4 の修正)。 */
export function ContributionApprovals({ facilityId, approvals }: { facilityId: number; approvals: ContributionApprovalView[] }) {
  if (approvals.length === 0) {
    return <p className="empty">回答の稟議はまだない。上の拠出の行から起案する。</p>
  }
  return (
    <div className="table-wrap">
      <table className="ledger">
        <thead>
          <tr>
            <th>#</th>
            <th>参加金融機関</th>
            <th className="num">版</th>
            <th>回答</th>
            <th>状態</th>
            <th>回答を</th>
            <th>起案・決裁</th>
            <th>決める(決裁者として)</th>
          </tr>
        </thead>
        <tbody>
          {[...approvals].reverse().map((g) => (
            <ApprovalRow key={g.id} facilityId={facilityId} approval={g} />
          ))}
        </tbody>
      </table>
    </div>
  )
}
