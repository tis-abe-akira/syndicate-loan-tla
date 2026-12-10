import { Link, useRouterState } from '@tanstack/react-router'
import { TodayControl } from './TodayControl'

/** すべてのページの上: アプリの名前、案件とファシリティへの移動、開発用の「今日」。 */
export function Header() {
  const { pathname, hash } = useRouterState({ select: (s) => ({ pathname: s.location.pathname, hash: s.location.hash }) })
  const inFacilities = pathname.startsWith('/facilities') || (pathname === '/' && hash === 'facilities')
  const inDeals = pathname.startsWith('/deals') || (pathname === '/' && !inFacilities)
  return (
    <header className="app-header">
      <Link to="/" className="app-name">
        シンジケートローン<small>TLA+ 修正版</small>
      </Link>
      <nav className="app-nav" aria-label="主な移動">
        <Link to="/" hash="deals" activeOptions={{ exact: true, includeHash: true }} data-active={inDeals}>
          案件
        </Link>
        <Link to="/" hash="facilities" activeOptions={{ exact: true, includeHash: true }} data-active={inFacilities}>
          ファシリティ
        </Link>
      </nav>
      <TodayControl />
    </header>
  )
}
