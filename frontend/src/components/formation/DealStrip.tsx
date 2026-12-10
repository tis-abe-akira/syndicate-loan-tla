import type { DealStatus } from '../../api/client'
import { DEAL_STATUS, dealStrip, type StripStep } from '../../lib/labels'

function Step({ step }: { step: StripStep }) {
  const { label, tone } = DEAL_STATUS[step.status]
  return (
    <li aria-current={step.state === 'current' ? 'step' : undefined}>
      <span className={`strip-step${step.state === 'current' ? ` tone-${tone}` : ''}`} data-state={step.state}>
        {label}
      </span>
    </li>
  )
}

/** 融資案件の状態の帯: 準備中 → 組成中 → 組成済み、と終わりの状態(取下げ・謝絶)。 */
export function DealStrip({ status }: { status: DealStatus }) {
  const { path, terminals } = dealStrip(status)
  return (
    <div className="strip" aria-label={`融資案件の状態: ${DEAL_STATUS[status].label}`}>
      <ol>
        {path.map((step) => (
          <Step key={step.status} step={step} />
        ))}
      </ol>
      <span className="divider" aria-hidden />
      <ol className="terminals" aria-label="終わりの状態">
        {terminals.map((step) => (
          <Step key={step.status} step={step} />
        ))}
      </ol>
    </div>
  )
}
