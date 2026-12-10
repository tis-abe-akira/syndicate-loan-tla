import { useQuery } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { clockQuery, useSetClock } from '../api/queries'
import { addDays, addMonths } from '../lib/dates'
import { formatDateWithWeekday } from '../lib/format'

/**
 * 開発用の「今日」(バックエンドの /api/dev/clock)。実行日や返済日を迎えるために日付を進める。
 * 変えるとすべてのクエリを取得し直す。dev プロファイルでないバックエンドでは動かせないと出す。
 */
export function TodayControl() {
  const clock = useQuery(clockQuery())
  const setClock = useSetClock()
  const [picked, setPicked] = useState('')

  if (clock.isPending) {
    return (
      <div className="today">
        <span className="label">今日</span>
        <span className="muted">読み込み中…</span>
      </div>
    )
  }
  if (clock.isError) {
    return (
      <div className="today" title={clock.error.problem.detail}>
        <span className="label">今日</span>
        <span className="reason">dev プロファイルのバックエンドでだけ動かせる</span>
      </div>
    )
  }

  const today = clock.data.today
  const pending = setClock.isPending
  const pick = (e: FormEvent) => {
    e.preventDefault()
    if (picked !== '') setClock.mutate(picked, { onSuccess: () => setPicked('') })
  }
  return (
    <form className="today" onSubmit={pick} aria-label="今日を動かす">
      <span className="label">今日</span>
      <output className="date" aria-live="polite">
        {formatDateWithWeekday(today)}
      </output>
      <button type="button" className="btn btn-small" disabled={pending} onClick={() => setClock.mutate(addDays(today, 1))}>
        +1日
      </button>
      <button type="button" className="btn btn-small" disabled={pending} onClick={() => setClock.mutate(addMonths(today, 1))}>
        +1か月
      </button>
      <input
        type="date"
        aria-label="移る日付"
        value={picked}
        min="2000-01-01"
        onChange={(e) => setPicked(e.target.value)}
        disabled={pending}
      />
      <button type="submit" className="btn btn-small" disabled={pending || picked === ''} title={picked === '' ? '日付を選ぶ' : undefined}>
        この日にする
      </button>
      {pending && <span className="spinner" aria-label="今日を変えている" />}
      {setClock.error && (
        <span className="reason" role="alert">
          {setClock.error.problem.detail}
        </span>
      )}
    </form>
  )
}
