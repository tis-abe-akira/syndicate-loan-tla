import { useId, useState } from 'react'
import type { Finding } from '../lib/findings'

/** 発見事項(F-1〜F-6)の印。押すと、仕様どおりだと何が起きるかと、修正版がどうしたかを開く。 */
export function FindingBadge({ finding }: { finding: Finding }) {
  const [open, setOpen] = useState(false)
  const panelId = useId()
  return (
    <div className="stack stack-start stack-tight">
      <button
        type="button"
        className="finding-badge"
        aria-expanded={open}
        aria-controls={panelId}
        title={`${finding.id} ${finding.title}`}
        onClick={() => setOpen((o) => !o)}
      >
        {finding.id}
        <span className="finding-title">{finding.title}</span>
        <span aria-hidden>{open ? '▴' : '▾'}</span>
      </button>
      {open && (
        <div id={panelId} className="finding-panel" role="note" aria-label={`${finding.id} の説明`}>
          <p className="title">
            {finding.id}({finding.area}){finding.title}
          </p>
          <dl>
            <dt>仕様どおりだと</dt>
            <dd>{finding.problem}</dd>
            <dt>修正版({finding.fixName})</dt>
            <dd>{finding.fix}</dd>
            <dt>反例を出す検査</dt>
            <dd className="mono">{finding.check}</dd>
          </dl>
        </div>
      )}
    </div>
  )
}
