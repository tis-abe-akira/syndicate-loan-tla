import type { StatusLabel } from '../lib/labels'

export function StatusBadge({ status }: { status: StatusLabel }) {
  return <span className={`badge tone-${status.tone}`}>{status.label}</span>
}
