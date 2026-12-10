import { findingForCode } from '../lib/findings'
import type { ApiProblem } from '../lib/problem'
import { FindingBadge } from './FindingBadge'

/**
 * API が操作を拒んだ理由を、失敗した操作のそばに出す。エラーコードが発見事項の修正版のガードなら、
 * その発見事項の印を添える。
 */
export function Rejection({ error, title = '拒否' }: { error: ApiProblem | null | undefined; title?: string }) {
  if (!error) return null
  const { status, code, detail } = error.problem
  const finding = findingForCode(code)
  return (
    <div className="rejection" role="alert">
      <div className="rejection-head">
        <span>
          {title}
          {status > 0 && ` ${status}`}
        </span>
        {code && <span className="mono">{code}</span>}
      </div>
      <p className="rejection-detail">{detail}</p>
      {finding && (
        <div className="stack stack-start stack-tight">
          <span className="muted">関係する発見事項(押すと説明が開く)</span>
          <FindingBadge finding={finding} />
        </div>
      )}
    </div>
  )
}
