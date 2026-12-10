import { api, type DealView } from '../../api/client'
import { useDealMutation } from '../../api/queries'
import { DEAL_STATUS } from '../../lib/labels'
import { Action } from '../Action'

/** 取下げ(借り手)と謝絶(リード銀行)。どちらも終わりの状態で、ファシリティを破棄する。 */
export function CloseDeal({ deal }: { deal: DealView }) {
  const withdraw = useDealMutation(() => api.withdraw(deal.id))
  const decline = useDealMutation(() => api.decline(deal.id))
  const now = DEAL_STATUS[deal.status].label
  const busy = withdraw.isPending || decline.isPending
  return (
    <div className="stack">
      <div className="stack stack-tight">
        <Action
          variant="danger"
          label="取り下げる(借り手)"
          onRun={() => withdraw.mutate()}
          pending={withdraw.isPending}
          disabledReason={deal.status !== 'PREPARING' ? `取り下げられるのは組成準備中だけ(今は${now})` : busy ? '処理中' : null}
          error={withdraw.error}
        />
        <p className="hint">借り手が申し込みを取り下げる(FR-041)。組成中のファシリティは破棄する。</p>
      </div>
      <div className="stack stack-tight">
        <Action
          variant="danger"
          label="謝絶する(リード銀行)"
          onRun={() => decline.mutate()}
          pending={decline.isPending}
          disabledReason={
            deal.status !== 'PREPARING' && deal.status !== 'FORMING'
              ? `謝絶できるのは組成済みでない融資案件だけ(今は${now})`
              : busy
                ? '処理中'
                : null
          }
          error={decline.error}
        />
        <p className="hint">
          組成の稟議が判断待ちでも謝絶できる。判断待ちの稟議は無効になり、後から承認されても FIXED のファシリティはできない(F-2 の修正)。
        </p>
      </div>
    </div>
  )
}
