import { useState, type FormEvent } from 'react'
import { api, type AnswerRequest, type DealView, type OrganizationView, type ParticipantView } from '../../api/client'
import { useDealMutation } from '../../api/queries'
import { formatAmount, parseAmount } from '../../lib/format'
import { PARTICIPANT_ROLE, PARTICIPATION_STATUS } from '../../lib/labels'
import { ActionButton } from '../Action'
import { Rejection } from '../Rejection'
import { StatusBadge } from '../StatusBadge'

/** 出資者を招く。組成準備中の融資案件に、まだ参加していない金融機関を足す。 */
function InviteForm({ deal, organizations }: { deal: DealView; organizations: OrganizationView[] }) {
  const joined = new Set(deal.participants.map((p) => p.organizationId))
  const candidates = organizations.filter((o) => o.kind === 'FINANCIAL_INSTITUTION' && !joined.has(o.id))
  const [picked, setPicked] = useState('')
  const invite = useDealMutation((organizationId: number) => api.invite(deal.id, { organizationId }))
  const organizationId = picked === '' ? candidates[0]?.id : Number(picked)

  const reason =
    deal.status !== 'PREPARING'
      ? '出資者を招けるのは組成準備中だけ'
      : organizationId === undefined
        ? '招ける金融機関がない(一覧のページで組織を登録する)'
        : null
  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (reason === null && organizationId !== undefined) invite.mutate(organizationId, { onSuccess: () => setPicked('') })
  }
  return (
    <form className="form" onSubmit={submit} aria-label="出資者を招く">
      <div className="fields">
        <label className="field">
          招く金融機関
          <select value={organizationId ?? ''} onChange={(e) => setPicked(e.target.value)} disabled={candidates.length === 0}>
            {candidates.map((o) => (
              <option key={o.id} value={o.id}>
                {o.name}
              </option>
            ))}
          </select>
        </label>
        <ActionButton type="submit" label="招く" pending={invite.isPending} disabledReason={reason} />
      </div>
      <Rejection error={invite.error} />
    </form>
  )
}

/**
 * 出資者の行。応諾(応諾額を添える)か見送りで回答する。組成の稟議を起案した後も押せる。
 * 押すとバックエンドが PARTICIPATION_LOCKED(F-1)で拒み、その理由が行の下に出る。
 */
function InvestorRow({ dealId, participant }: { dealId: number; participant: ParticipantView }) {
  const [amount, setAmount] = useState(participant.commitmentAmount === null ? '' : String(participant.commitmentAmount))
  const answer = useDealMutation((body: AnswerRequest) => api.answerParticipation(dealId, participant.organizationId, body))
  const parsed = parseAmount(amount)
  const acceptReason = parsed === null || parsed === 0 ? '応諾額を 1 以上の整数で入れる' : null
  const last = answer.variables?.answer

  return (
    <>
      <tr>
        <td className="name">{participant.organizationName}</td>
        <td className="name">{PARTICIPANT_ROLE[participant.role]}</td>
        <td>
          <StatusBadge status={PARTICIPATION_STATUS[participant.status]} />
        </td>
        <td className="num">{participant.commitmentAmount === null ? '—' : formatAmount(participant.commitmentAmount)}</td>
        <td className="actions">
          <div className="row">
            <input
              inputMode="numeric"
              aria-label={`${participant.organizationName} の応諾額`}
              placeholder="応諾額"
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
              size={12}
              aria-invalid={amount !== '' && parsed === null}
            />
            <button
              type="button"
              className="btn btn-small"
              disabled={answer.isPending || acceptReason !== null}
              title={acceptReason ?? undefined}
              aria-busy={answer.isPending && last === 'ACCEPTED'}
              aria-label={`${participant.organizationName} として応諾`}
              onClick={() => parsed !== null && answer.mutate({ answer: 'ACCEPTED', commitmentAmount: parsed })}
            >
              {answer.isPending && last === 'ACCEPTED' && <span className="spinner" aria-hidden />}
              応諾
            </button>
            <button
              type="button"
              className="btn btn-small"
              disabled={answer.isPending}
              aria-busy={answer.isPending && last === 'DECLINED'}
              aria-label={`${participant.organizationName} として見送り`}
              onClick={() => answer.mutate({ answer: 'DECLINED', commitmentAmount: 0 })}
            >
              {answer.isPending && last === 'DECLINED' && <span className="spinner" aria-hidden />}
              見送り
            </button>
          </div>
        </td>
      </tr>
      {answer.error && (
        <tr className="row-detail">
          <td colSpan={5}>
            <Rejection error={answer.error} />
          </td>
        </tr>
      )}
    </>
  )
}

export function Participants({ deal, organizations }: { deal: DealView; organizations: OrganizationView[] }) {
  const lead = deal.participants.filter((p) => p.role === 'LEAD_ARRANGER')
  const investors = deal.participants.filter((p) => p.role === 'INVESTOR')
  return (
    <div className="stack">
      <div className="table-wrap">
        <table className="ledger">
          <thead>
            <tr>
              <th>組織</th>
              <th>役割</th>
              <th>回答</th>
              <th className="num">応諾額(円)</th>
              <th>回答する(出資者として)</th>
            </tr>
          </thead>
          <tbody>
            {lead.map((p) => (
              <tr key={p.organizationId}>
                <td className="name">{p.organizationName}</td>
                <td className="name">{PARTICIPANT_ROLE[p.role]}</td>
                <td>
                  <StatusBadge status={PARTICIPATION_STATUS[p.status]} />
                </td>
                <td className="num">—</td>
                <td className="reason">リード銀行の持分は応諾額で裏付けない</td>
              </tr>
            ))}
            {investors.map((p) => (
              <InvestorRow key={p.organizationId} dealId={deal.id} participant={p} />
            ))}
          </tbody>
        </table>
      </div>
      {investors.length === 0 && <p className="empty">出資者はまだいない。下から金融機関を招く。</p>}
      <InviteForm deal={deal} organizations={organizations} />
    </div>
  )
}
