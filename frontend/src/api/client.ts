import { ApiProblem, parseProblem, UNREACHABLE } from '../lib/problem'
import type { components } from './schema.gen'

// 型はすべてバックエンドの OpenAPI から生成した schema.gen.ts から取る(mise run gen:api で作り直す)。
type Schemas = components['schemas']

export type OrganizationView = Schemas['OrganizationView']
export type OrganizationKind = OrganizationView['kind']
export type RegisterOrganizationRequest = Schemas['RegisterOrganizationRequest']

export type DealView = Schemas['DealView']
export type DealStatus = DealView['status']
export type ParticipantView = Schemas['ParticipantView']
export type FacilityView = Schemas['FacilityView']
export type FormationApprovalView = Schemas['FormationApprovalView']
export type ShareView = Schemas['ShareView']
export type CreateDealRequest = Schemas['CreateDealRequest']
export type InviteRequest = Schemas['InviteRequest']
export type AnswerRequest = Schemas['AnswerRequest']
export type FormFacilityRequest = Schemas['FormFacilityRequest']
export type DecisionRequest = Schemas['DecisionRequest']
export type Decision = DecisionRequest['decision']

export type FacilityLendingView = Schemas['FacilityLendingView']
export type LoanView = Schemas['LoanView']
export type DrawdownView = Schemas['DrawdownView']
export type ContributionView = Schemas['ContributionView']
export type ContributionApprovalView = Schemas['ContributionApprovalView']
export type ScheduleItemView = Schemas['ScheduleItemView']
export type DistributionView = Schemas['DistributionView']
export type RequestDrawdownRequest = Schemas['RequestDrawdownRequest']
export type AmountRequest = Schemas['AmountRequest']
export type DraftAnswerRequest = Schemas['DraftAnswerRequest']
export type RespecifyRequest = Schemas['RespecifyRequest']
export type PaymentRequest = Schemas['PaymentRequest']

export type ClockView = Schemas['ClockView']
export type SetClockRequest = Schemas['SetClockRequest']

type Method = 'GET' | 'POST' | 'PUT'

/**
 * API を呼ぶ。失敗はすべて ApiProblem にして投げる(つながらない・拒まれた・本文が読めない)。
 * 画面は Problem の {status, code, detail} だけを見る。
 */
async function request<T>(method: Method, path: string, body?: unknown): Promise<T> {
  let response: Response
  try {
    response = await fetch(path, {
      method,
      headers: body === undefined ? { Accept: 'application/json' } : { Accept: 'application/json', 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiProblem(UNREACHABLE)
  }
  const text = await response.text()
  let json: unknown
  try {
    json = text === '' ? undefined : JSON.parse(text)
  } catch {
    json = undefined
  }
  if (!response.ok) throw new ApiProblem(parseProblem(response.status, json))
  if (json === undefined) {
    throw new ApiProblem({ status: response.status, code: null, detail: '応答の本文を読めない' })
  }
  return json as T
}

const deal = (dealId: number) => `/api/deals/${dealId}`
const facility = (facilityId: number) => `/api/facilities/${facilityId}`

export const api = {
  organizations: () => request<OrganizationView[]>('GET', '/api/organizations'),
  registerOrganization: (body: RegisterOrganizationRequest) => request<OrganizationView>('POST', '/api/organizations', body),

  // 組成(融資案件の集約)。操作の応答は、操作の後の融資案件の全体。
  deals: () => request<DealView[]>('GET', '/api/deals'),
  deal: (dealId: number) => request<DealView>('GET', deal(dealId)),
  createDeal: (body: CreateDealRequest) => request<DealView>('POST', '/api/deals', body),
  invite: (dealId: number, body: InviteRequest) => request<DealView>('POST', `${deal(dealId)}/participants`, body),
  answerParticipation: (dealId: number, organizationId: number, body: AnswerRequest) =>
    request<DealView>('PUT', `${deal(dealId)}/participants/${organizationId}/answer`, body),
  formFacility: (dealId: number, body: FormFacilityRequest) => request<DealView>('PUT', `${deal(dealId)}/facility`, body),
  submitFormationApproval: (dealId: number) => request<DealView>('POST', `${deal(dealId)}/formation-approvals`),
  decideFormationApproval: (dealId: number, approvalId: number, body: DecisionRequest) =>
    request<DealView>('POST', `${deal(dealId)}/formation-approvals/${approvalId}/decision`, body),
  withdraw: (dealId: number) => request<DealView>('POST', `${deal(dealId)}/withdrawal`),
  decline: (dealId: number) => request<DealView>('POST', `${deal(dealId)}/declination`),

  // 貸出(ファシリティの集約)。操作の応答は、操作の後のファシリティの貸出の全体。
  facilities: () => request<FacilityLendingView[]>('GET', '/api/facilities'),
  facility: (facilityId: number) => request<FacilityLendingView>('GET', facility(facilityId)),
  requestDrawdown: (facilityId: number, body: RequestDrawdownRequest) =>
    request<FacilityLendingView>('POST', `${facility(facilityId)}/drawdowns`, body),
  draftAnswer: (facilityId: number, drawdownId: number, organizationId: number, body: DraftAnswerRequest) =>
    request<FacilityLendingView>(
      'POST',
      `${facility(facilityId)}/drawdowns/${drawdownId}/contributions/${organizationId}/approvals`,
      body,
    ),
  decideContributionApproval: (facilityId: number, approvalId: number, body: DecisionRequest) =>
    request<FacilityLendingView>('POST', `${facility(facilityId)}/contribution-approvals/${approvalId}/decision`, body),
  respecify: (facilityId: number, drawdownId: number, body: RespecifyRequest) =>
    request<FacilityLendingView>('PUT', `${facility(facilityId)}/drawdowns/${drawdownId}/requested-amounts`, body),
  execute: (facilityId: number, drawdownId: number) =>
    request<FacilityLendingView>('POST', `${facility(facilityId)}/drawdowns/${drawdownId}/execution`),
  cancel: (facilityId: number, drawdownId: number) =>
    request<FacilityLendingView>('POST', `${facility(facilityId)}/drawdowns/${drawdownId}/cancellation`),
  recordPayment: (facilityId: number, scheduleItemId: number, body: PaymentRequest) =>
    request<FacilityLendingView>('POST', `${facility(facilityId)}/schedule-items/${scheduleItemId}/repayment`, body),
  overdueCheck: (facilityId: number) => request<FacilityLendingView>('POST', `${facility(facilityId)}/overdue-check`),

  // 開発用の「今日」(dev プロファイルだけ)
  clock: () => request<ClockView>('GET', '/api/dev/clock'),
  setClock: (body: SetClockRequest) => request<ClockView>('PUT', '/api/dev/clock', body),
}
