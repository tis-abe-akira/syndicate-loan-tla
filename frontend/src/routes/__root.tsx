import type { QueryClient } from '@tanstack/react-query'
import { createRootRouteWithContext, Link, Outlet } from '@tanstack/react-router'
import { Header } from '../components/Header'

export const Route = createRootRouteWithContext<{ queryClient: QueryClient }>()({
  component: () => (
    <>
      <Header />
      <main className="page">
        <Outlet />
      </main>
    </>
  ),
  notFoundComponent: () => (
    <div className="empty">
      このページはない。<Link to="/">案件の一覧へ</Link>
    </div>
  ),
})
