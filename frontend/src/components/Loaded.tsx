import type { UseQueryResult } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import type { ApiProblem } from '../lib/problem'
import { Rejection } from './Rejection'

/** クエリの読み込み中・失敗・成功を出し分ける。成功したら children にデータを渡す。 */
export function Loaded<T>({
  query,
  children,
}: {
  query: UseQueryResult<T, ApiProblem>
  children: (data: T) => ReactNode
}) {
  if (query.isPending) {
    return (
      <p className="muted row" aria-busy>
        <span className="spinner" aria-hidden />
        読み込み中…
      </p>
    )
  }
  if (query.isError) return <Rejection error={query.error} title="読み込めない" />
  return <>{children(query.data)}</>
}
