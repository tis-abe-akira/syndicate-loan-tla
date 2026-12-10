import { useQuery } from '@tanstack/react-query'
import { createFileRoute, Link } from '@tanstack/react-router'
import type { DealView, OrganizationView } from '../api/client'
import { clockQuery, dealQuery, organizationsQuery } from '../api/queries'
import { CloseDeal } from '../components/formation/CloseDeal'
import { DealStrip } from '../components/formation/DealStrip'
import { FacilityEditor } from '../components/formation/FacilityEditor'
import { FacilitySummary } from '../components/formation/FacilitySummary'
import { FormationApprovals } from '../components/formation/FormationApprovals'
import { Participants } from '../components/formation/Participants'
import { Loaded } from '../components/Loaded'
import { localToday } from '../lib/dates'
import { DEAL_STATUS } from '../lib/labels'

export const Route = createFileRoute('/deals/$dealId')({
  params: {
    parse: (raw) => ({ dealId: Number(raw.dealId) }),
    stringify: ({ dealId }) => ({ dealId: String(dealId) }),
  },
  component: DealPage,
})

function DealPage() {
  const { dealId } = Route.useParams()
  const deal = useQuery(dealQuery(dealId))
  const organizations = useQuery(organizationsQuery())
  const clock = useQuery(clockQuery())
  const today = clock.data?.today ?? localToday()
  return (
    <Loaded query={deal}>
      {(data) => <Formation deal={data} organizations={organizations.data ?? []} today={today} />}
    </Loaded>
  )
}

/** 組成(Formation.tla): 出資者の招待と回答、ファシリティの組成、組成の稟議、取下げ・謝絶。 */
function Formation({ deal, organizations, today }: { deal: DealView; organizations: OrganizationView[]; today: string }) {
  return (
    <>
      <div className="page-head">
        <p className="crumbs">
          <Link to="/" hash="deals">
            融資案件
          </Link>{' '}
          / #{deal.id}
        </p>
        <h1>
          {deal.borrowerName} の融資案件 #{deal.id}
        </h1>
        <p className="subtitle">
          {deal.purpose}・{deal.currency}・リード銀行 {deal.leadName}
        </p>
        <DealStrip status={deal.status} />
      </div>

      {deal.status === 'FORMED' && deal.facility && (
        <div className="callout" role="status">
          <span>組成済み。ファシリティは FIXED になった。ドローダウンと返済はファシリティのページで進める。</span>
          <Link to="/facilities/$facilityId" params={{ facilityId: deal.facility.id }} className="btn btn-primary">
            ファシリティ #{deal.facility.id} へ
          </Link>
        </div>
      )}

      <div className="grid-2">
        <section className="section" aria-labelledby="participants-title">
          <div className="section-head">
            <h2 id="participants-title">参加者</h2>
            <span className="aside">出資者を招き、出資者として応諾・見送りを回答する</span>
          </div>
          <Participants deal={deal} organizations={organizations} />
        </section>

        <section className="section" aria-labelledby="facility-title">
          <div className="section-head">
            <h2 id="facility-title">ファシリティ</h2>
            <span className="aside">リード銀行として期間と持分を決める</span>
          </div>
          {deal.facility && <FacilitySummary facility={deal.facility} />}
          {deal.status === 'PREPARING' ? (
            <div className={deal.facility ? 'subsection' : undefined}>
              {deal.facility && <h3>修正する</h3>}
              <FacilityEditor key={deal.version} deal={deal} today={today} />
            </div>
          ) : (
            !deal.facility && <p className="empty">ファシリティはない(今は{DEAL_STATUS[deal.status].label})。</p>
          )}
          {deal.status !== 'PREPARING' && deal.facility && (
            <p className="hint">組成・修正できるのは組成準備中だけ(今は{DEAL_STATUS[deal.status].label})。</p>
          )}
        </section>
      </div>

      <div className="grid-2">
        <section className="section" aria-labelledby="approvals-title">
          <div className="section-head">
            <h2 id="approvals-title">組成の稟議</h2>
            <span className="aside">承認されるとファシリティは FIXED、融資案件は組成済み</span>
          </div>
          <FormationApprovals deal={deal} />
        </section>

        <section className="section" aria-labelledby="close-title">
          <div className="section-head">
            <h2 id="close-title">取下げ・謝絶</h2>
          </div>
          <CloseDeal deal={deal} />
        </section>
      </div>
    </>
  )
}
