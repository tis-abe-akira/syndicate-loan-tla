import { queryOptions, useMutation, useQueryClient, type QueryClient } from '@tanstack/react-query'
import type { ApiProblem } from '../lib/problem'
import { api, type ClockView, type DealView, type FacilityLendingView, type OrganizationView } from './client'

// client.ts は失敗をすべて ApiProblem にして投げるので、クエリと操作のエラーの型もそれにする。
declare module '@tanstack/react-query' {
  interface Register {
    defaultError: ApiProblem
  }
}

export const keys = {
  organizations: ['organizations'] as const,
  deals: ['deals'] as const,
  deal: (dealId: number) => ['deals', dealId] as const,
  facilities: ['facilities'] as const,
  facility: (facilityId: number) => ['facilities', facilityId] as const,
  clock: ['clock'] as const,
}

export const organizationsQuery = () => queryOptions({ queryKey: keys.organizations, queryFn: api.organizations })
export const dealsQuery = () => queryOptions({ queryKey: keys.deals, queryFn: api.deals })
export const dealQuery = (dealId: number) => queryOptions({ queryKey: keys.deal(dealId), queryFn: () => api.deal(dealId) })
export const facilitiesQuery = () => queryOptions({ queryKey: keys.facilities, queryFn: api.facilities })
export const facilityQuery = (facilityId: number) =>
  queryOptions({ queryKey: keys.facility(facilityId), queryFn: () => api.facility(facilityId) })
export const clockQuery = () => queryOptions({ queryKey: keys.clock, queryFn: api.clock })

function upsert<T>(list: T[] | undefined, item: T, same: (a: T) => boolean): T[] | undefined {
  if (list === undefined) return undefined
  return list.some(same) ? list.map((x) => (same(x) ? item : x)) : [...list, item]
}

/** 操作の応答は融資案件の全体なので、そのままキャッシュに書く(取得し直さない)。 */
export function writeDeal(client: QueryClient, deal: DealView): void {
  client.setQueryData(keys.deal(deal.id), deal)
  client.setQueryData<DealView[]>(keys.deals, (list) => upsert(list, deal, (d) => d.id === deal.id))
}

/** 操作の応答はファシリティの貸出の全体なので、そのままキャッシュに書く(取得し直さない)。 */
export function writeFacility(client: QueryClient, view: FacilityLendingView): void {
  client.setQueryData(keys.facility(view.facilityId), view)
  client.setQueryData<FacilityLendingView[]>(keys.facilities, (list) =>
    upsert(list, view, (f) => f.facilityId === view.facilityId),
  )
}

/** 融資案件の操作。成功したら応答をキャッシュに書く。失敗は mutation.error(ApiProblem)に残る。 */
export function useDealMutation<V = void>(operation: (variables: V) => Promise<DealView>) {
  const client = useQueryClient()
  return useMutation({ mutationFn: operation, onSuccess: (deal) => writeDeal(client, deal) })
}

/** ファシリティの貸出の操作。成功したら応答をキャッシュに書く。 */
export function useFacilityMutation<V = void>(operation: (variables: V) => Promise<FacilityLendingView>) {
  const client = useQueryClient()
  return useMutation({ mutationFn: operation, onSuccess: (view) => writeFacility(client, view) })
}

export function useRegisterOrganization() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: api.registerOrganization,
    onSuccess: (organization) =>
      client.setQueryData<OrganizationView[]>(keys.organizations, (list) =>
        upsert(list, organization, (o) => o.id === organization.id),
      ),
  })
}

/**
 * 開発用の「今日」を変える。今日が変わると、延滞や実行日の判定など、すべての応答が変わりうるので、
 * すべてのクエリを無効にして取得し直す。
 */
export function useSetClock() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (today: string) => api.setClock({ today }),
    onSuccess: async (clock: ClockView) => {
      client.setQueryData(keys.clock, clock)
      await client.invalidateQueries()
    },
  })
}
