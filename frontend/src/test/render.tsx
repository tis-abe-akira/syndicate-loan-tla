import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import type { ReactElement } from 'react'
import { vi } from 'vitest'

/** テスト用の QueryClient で包んで描く。キャッシュを確かめられるよう client も返す。 */
export function renderWithClient(ui: ReactElement) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return { client, ...render(<QueryClientProvider client={client}>{ui}</QueryClientProvider>) }
}

export type Sent = { method: string; url: string; body: unknown }

/**
 * fetch を差し替え、送られた要求を記録する。reply は送られた要求ごとに、返す状態と本文を決める。
 * 後片付けは vi.unstubAllGlobals()。
 */
export function stubFetch(reply: (sent: Sent) => { status: number; body: unknown }) {
  const sent: Sent[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string, init?: RequestInit) => {
      const request = {
        method: init?.method ?? 'GET',
        url,
        body: typeof init?.body === 'string' ? JSON.parse(init.body) : undefined,
      }
      sent.push(request)
      const { status, body } = reply(request)
      const contentType = status >= 400 ? 'application/problem+json' : 'application/json'
      return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': contentType } })
    }),
  )
  return sent
}

/** RFC 9457 の本文。 */
export function problem(status: number, code: string, detail: string) {
  return { type: 'about:blank', title: 'rejected', status, detail, code }
}
