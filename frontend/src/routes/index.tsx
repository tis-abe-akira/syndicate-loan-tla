import { useQuery } from '@tanstack/react-query'
import { createFileRoute } from '@tanstack/react-router'
import { dealsQuery, facilitiesQuery, organizationsQuery } from '../api/queries'
import { CreateDealForm } from '../components/home/CreateDealForm'
import { DealsTable } from '../components/home/DealsTable'
import { FacilitiesTable } from '../components/home/FacilitiesTable'
import { Organizations } from '../components/home/Organizations'
import { Loaded } from '../components/Loaded'

export const Route = createFileRoute('/')({ component: Home })

function Home() {
  const deals = useQuery(dealsQuery())
  const facilities = useQuery(facilitiesQuery())
  const organizations = useQuery(organizationsQuery())
  return (
    <>
      <div className="page-head">
        <h1>融資案件とファシリティ</h1>
        <p className="subtitle">
          組成 → ドローダウン → 返済を、リード銀行・出資者・稟議の決裁者を 1 人で演じて進める。拒まれた操作には、理由と、そのガードの元になった発見事項(F-1〜F-6)が出る。
        </p>
      </div>

      <section id="deals" className="section" aria-labelledby="deals-title">
        <div className="section-head">
          <h2 id="deals-title">融資案件</h2>
        </div>
        <Loaded query={deals}>{(data) => <DealsTable deals={data} />}</Loaded>
      </section>

      <section id="facilities" className="section" aria-labelledby="facilities-title">
        <div className="section-head">
          <h2 id="facilities-title">FIXED のファシリティ</h2>
          <span className="aside">組成済みの融資案件のファシリティ。ドローダウンと返済はここから</span>
        </div>
        <Loaded query={facilities}>{(data) => <FacilitiesTable facilities={data} deals={deals.data ?? []} />}</Loaded>
      </section>

      <div className="grid-2">
        <section className="section" aria-labelledby="create-deal-title">
          <h2 id="create-deal-title">融資案件を作る</h2>
          <Loaded query={organizations}>{(data) => <CreateDealForm organizations={data} />}</Loaded>
        </section>
        <section className="section" aria-labelledby="organizations-title">
          <h2 id="organizations-title">組織</h2>
          <Loaded query={organizations}>{(data) => <Organizations organizations={data} />}</Loaded>
        </section>
      </div>
    </>
  )
}
