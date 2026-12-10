import { useQuery } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import type { FacilityLendingView } from '../api/client'
import { facilityQuery } from '../api/queries'
import { CurrentDrawdown } from '../components/lending/CurrentDrawdown'
import { DrawdownHistory } from '../components/lending/DrawdownHistory'
import { DrawdownRequestForm } from '../components/lending/DrawdownRequestForm'
import { LoanPanel } from '../components/lending/LoanPanel'
import { RepaymentSchedule } from '../components/lending/RepaymentSchedule'
import { SharePies } from '../components/lending/SharePies'
import { Loaded } from '../components/Loaded'
import { StatusBadge } from '../components/StatusBadge'
import { formatAmount, formatDateWithWeekday } from '../lib/format'
import { requestedDrawdown } from '../lib/lending'
import { LOAN_STATUS } from '../lib/labels'

export const Route = createFileRoute('/facilities/$facilityId')({
  params: {
    parse: (raw) => ({ facilityId: Number(raw.facilityId) }),
    stringify: ({ facilityId }) => ({ facilityId: String(facilityId) }),
  },
  component: FacilityPage,
})

function FacilityPage() {
  const { facilityId } = Route.useParams()
  const facility = useQuery(facilityQuery(facilityId))
  return <Loaded query={facility}>{(view) => <Lending view={view} />}</Loaded>
}

function Metric({ label, value, unit }: { label: string; value: React.ReactNode; unit?: string }) {
  return (
    <div className="metric">
      <span className="label">{label}</span>
      <span className="value num">
        {value}
        {unit && <span className="unit">{unit}</span>}
      </span>
    </div>
  )
}

/** 貸出(Drawdown.tla・Repayment.tla): シェアパイ、ドローダウンの依頼から実行、返済予定表と入金、遅延の判定。 */
function Lending({ view }: { view: FacilityLendingView }) {
  const current = requestedDrawdown(view)
  const executed = view.drawdowns.filter((d) => d.status === 'EXECUTED')
  return (
    <>
      <div className="page-head">
        <p className="crumbs">
          <Link to="/" hash="facilities">
            ファシリティ
          </Link>{' '}
          / #{view.facilityId}
        </p>
        <h1>ファシリティ #{view.facilityId}</h1>
        <p className="subtitle">
          <Link to="/deals/$dealId" params={{ dealId: view.dealId }}>
            融資案件 #{view.dealId}
          </Link>
          ・引き出せる期間 {view.startDate} 〜 {view.endDate}・今日 {formatDateWithWeekday(view.today)}
        </p>
      </div>

      <div className="metrics">
        <Metric label="コミットメント額" value={formatAmount(view.commitmentAmount)} unit="円" />
        <Metric label="利用可能額" value={formatAmount(view.availableAmount)} unit="円" />
        <Metric label="元本の残高" value={view.loan ? formatAmount(view.loan.outstandingPrincipal) : '—'} unit={view.loan ? '円' : undefined} />
        <Metric label="ローン" value={view.loan ? <StatusBadge status={LOAN_STATUS[view.loan.status]} /> : <span className="muted small">未実行</span>} />
      </div>

      <div className="grid-2">
        <section className="section" aria-labelledby="pies-title">
          <div className="section-head">
            <h2 id="pies-title">シェアパイ</h2>
            <span className="aside">各社のローンの持分 ≦ ファシリティの持分</span>
          </div>
          <SharePies view={view} />
        </section>
        <section className="section" aria-labelledby="request-title">
          <div className="section-head">
            <h2 id="request-title">ドローダウンを依頼する</h2>
            <span className="aside">リード銀行として</span>
          </div>
          <DrawdownRequestForm key={view.today} view={view} />
        </section>
      </div>

      <section className="section drawdown-card" aria-labelledby="current-title">
        <div className="section-head">
          <h2 id="current-title">依頼中のドローダウン{current && ` #${current.id}`}</h2>
          <span className="aside">参加金融機関として回答し、決裁者として決め、リード銀行として実行する</span>
        </div>
        {current ? <CurrentDrawdown key={current.id} view={view} drawdown={current} /> : <p className="empty">依頼中のドローダウンはない。上のフォームから依頼する。</p>}
      </section>

      <section className="section" aria-labelledby="schedule-title">
        <div className="section-head">
          <h2 id="schedule-title">返済予定表</h2>
          <span className="aside">入金は同じドローダウンの古い行から順に記録する(F-5 の修正)</span>
        </div>
        {executed.length === 0 ? (
          <p className="empty">実行したドローダウンはまだない。実行すると返済予定表ができる。</p>
        ) : (
          executed.map((d) => <RepaymentSchedule key={d.id} facilityId={view.facilityId} drawdown={d} today={view.today} />)
        )}
      </section>

      <div className="grid-2">
        <section className="section" aria-labelledby="loan-title">
          <div className="section-head">
            <h2 id="loan-title">ローン</h2>
          </div>
          <LoanPanel view={view} />
        </section>
        <section className="section" aria-labelledby="history-title">
          <div className="section-head">
            <h2 id="history-title">ドローダウンの履歴</h2>
          </div>
          <DrawdownHistory drawdowns={view.drawdowns} />
        </section>
      </div>
    </>
  )
}
