import { useState } from 'react'
import { api, type ContributionView, type DraftAnswerRequest, type DrawdownView } from '../../api/client'
import { useFacilityMutation } from '../../api/queries'
import { formatAmount, parseAmount } from '../../lib/format'
import { answerAmount, draftBlockReason, type AnswerKind } from '../../lib/lending'
import { CONTRIBUTION_ANSWER } from '../../lib/labels'
import { Rejection } from '../Rejection'
import { StatusBadge } from '../StatusBadge'
import { seriesClass } from './SharePies'

const ANSWERS: { answer: AnswerKind; label: string }[] = [
  { answer: 'ACCEPTED', label: '応諾' },
  { answer: 'DECLINED', label: '辞退' },
  { answer: 'INCREASED', label: '増額' },
]

/**
 * 1 社の拠出の行と、その参加金融機関として回答の稟議を起案する操作(UC-017)。
 * 起案には、この行に出ている依頼額の版を添える。版が変わっていれば、バックエンドが REVISION_MISMATCH で拒む。
 * 起案できない行(canDraft = false)も押せて、押すとバックエンドがその理由(F-4 の修正のガード)を返す。
 */
function ContributionRow({
  facilityId,
  drawdownId,
  contribution: c,
  series,
}: {
  facilityId: number
  drawdownId: number
  contribution: ContributionView
  series: number | undefined
}) {
  const [answer, setAnswer] = useState<AnswerKind>('ACCEPTED')
  const [increased, setIncreased] = useState('')
  const draft = useFacilityMutation((body: DraftAnswerRequest) =>
    api.draftAnswer(facilityId, drawdownId, c.organizationId, body),
  )
  const amount = answerAmount(answer, c.requestedAmount, parseAmount(increased))
  const blocked = draftBlockReason(c)

  return (
    <>
      <tr>
        <td>
          <span className="row">
            <span className={`swatch ${seriesClass(series)}`} aria-hidden />
            {c.organizationName}
          </span>
        </td>
        <td className="num">{formatAmount(c.requestedAmount)}</td>
        <td className="num">{c.requestRevision}</td>
        <td>
          <StatusBadge status={CONTRIBUTION_ANSWER[c.answer]} />
        </td>
        <td className="num">{c.answeredAmount === null ? '—' : formatAmount(c.answeredAmount)}</td>
        <td>{blocked === null ? <span className="ok">できる</span> : <span className="reason">{blocked}</span>}</td>
        <td className="actions">
          <div className="row">
            <select
              aria-label={`${c.organizationName} の回答`}
              value={answer}
              onChange={(e) => setAnswer(e.target.value as AnswerKind)}
            >
              {ANSWERS.map((a) => (
                <option key={a.answer} value={a.answer}>
                  {a.label}
                </option>
              ))}
            </select>
            <input
              inputMode="numeric"
              aria-label={`${c.organizationName} の拠出額`}
              size={11}
              disabled={answer !== 'INCREASED'}
              value={answer === 'INCREASED' ? increased : String(amount ?? '')}
              placeholder={answer === 'INCREASED' ? `> ${formatAmount(c.requestedAmount)}` : undefined}
              onChange={(e) => setIncreased(e.target.value)}
            />
            <button
              type="button"
              className="btn btn-small"
              disabled={draft.isPending || amount === null}
              aria-label={`${c.organizationName} の回答を起案する(版 ${c.requestRevision})`}
              title={amount === null ? '増額の拠出額を整数で入れる' : undefined}
              aria-busy={draft.isPending}
              onClick={() => amount !== null && draft.mutate({ answer, amount, requestRevision: c.requestRevision })}
            >
              {draft.isPending && <span className="spinner" aria-hidden />}
              起案(版 {c.requestRevision})
            </button>
          </div>
        </td>
      </tr>
      {draft.error && (
        <tr className="row-detail">
          <td colSpan={7}>
            <Rejection error={draft.error} />
          </td>
        </tr>
      )}
    </>
  )
}

/** 依頼中のドローダウンの拠出: 依頼額・版・回答・確定額と、参加金融機関ごとの回答の起案。 */
export function ContributionsTable({
  facilityId,
  drawdown,
  series = new Map(),
}: {
  facilityId: number
  drawdown: DrawdownView
  series?: Map<number, number>
}) {
  const requestedTotal = drawdown.contributions.reduce((sum, c) => sum + c.requestedAmount, 0)
  return (
    <div className="table-wrap">
      <table className="ledger">
        <thead>
          <tr>
            <th>参加金融機関</th>
            <th className="num">依頼額(円)</th>
            <th className="num">版</th>
            <th>回答</th>
            <th className="num">確定額(円)</th>
            <th>起案</th>
            <th>回答の稟議を起案する(参加金融機関として)</th>
          </tr>
        </thead>
        <tbody>
          {drawdown.contributions.map((c) => (
            <ContributionRow
              key={c.organizationId}
              facilityId={facilityId}
              drawdownId={drawdown.id}
              contribution={c}
              series={series.get(c.organizationId)}
            />
          ))}
        </tbody>
        <tfoot>
          <tr>
            <td>合計</td>
            <td className="num">{formatAmount(requestedTotal)}</td>
            <td />
            <td />
            <td className="num" aria-label="確定した拠出額の合計">
              {formatAmount(drawdown.confirmedTotal)}
            </td>
            <td colSpan={2} className={drawdown.confirmedTotal === drawdown.amount ? 'ok' : 'muted'}>
              引き出す額 {formatAmount(drawdown.amount)} 円
              {drawdown.confirmedTotal === drawdown.amount ? 'と一致' : drawdown.confirmedTotal > drawdown.amount ? 'を超えている' : 'に足りない'}
            </td>
          </tr>
        </tfoot>
      </table>
    </div>
  )
}
