import type { DealView, FormFacilityRequest, ParticipantView } from '../api/client'
import { addMonths } from './dates'
import { parseAmount } from './format'

/** ファシリティの編集の 1 行: リード銀行か、応諾した出資者の持分。amount は入力欄の文字のまま持つ。 */
export type ShareRow = {
  organizationId: number
  organizationName: string
  role: ParticipantView['role']
  /** 出資者の応諾額(持分の上限)。リード銀行は応諾額で裏付けないので null。 */
  commitmentAmount: number | null
  amount: string
}

export type FacilityDraft = { startDate: string; endDate: string; shares: ShareRow[] }

/**
 * 融資案件から編集の初期値を作る。行はリード銀行と応諾した出資者(UC-015 の持分を持てる参加者)。
 * 今のファシリティがあればその期間と持分、なければ今日から 1 年と空欄。
 */
export function initialFacilityDraft(deal: DealView, today: string): FacilityDraft {
  const current = new Map((deal.facility?.shares ?? []).map((s) => [s.organizationId, s.amount]))
  const holders = deal.participants.filter((p) => p.role === 'LEAD_ARRANGER' || p.status === 'ACCEPTED')
  const leadFirst = [...holders].sort((a, b) => Number(b.role === 'LEAD_ARRANGER') - Number(a.role === 'LEAD_ARRANGER'))
  return {
    startDate: deal.facility?.startDate ?? today,
    endDate: deal.facility?.endDate ?? addMonths(today, 12),
    shares: leadFirst.map((p) => ({
      organizationId: p.organizationId,
      organizationName: p.organizationName,
      role: p.role,
      commitmentAmount: p.role === 'INVESTOR' ? p.commitmentAmount : null,
      amount: current.has(p.organizationId) ? String(current.get(p.organizationId)) : '',
    })),
  }
}

export type DraftCheck = {
  /** コミットメント額 = 持分の合計(空欄は 0、読めない欄は数えない)。 */
  commitment: number
  /** 応諾額を超える持分の組織 ID。送ればバックエンドが SHARES_NOT_BACKED で拒む(UC-015 A5)。 */
  overCommitment: number[]
  /** 送れないときの理由(数でない入力、空の期間)。送れるなら null。業務ルールはバックエンドが判断する。 */
  blocked: string | null
}

export function checkDraft(draft: FacilityDraft): DraftCheck {
  let commitment = 0
  const overCommitment: number[] = []
  const unreadable: string[] = []
  for (const row of draft.shares) {
    const amount = row.amount.trim() === '' ? 0 : parseAmount(row.amount)
    if (amount === null) {
      unreadable.push(row.organizationName)
      continue
    }
    commitment += amount
    if (row.commitmentAmount !== null && amount > row.commitmentAmount) overCommitment.push(row.organizationId)
  }
  const blocked =
    draft.startDate === '' || draft.endDate === ''
      ? '引き出せる期間の始まりと終わりを入れる'
      : unreadable.length > 0
        ? `${unreadable.join('、')} の持分を 0 以上の整数にする`
        : null
  return { commitment, overCommitment, blocked }
}

/** 送る形。空欄は 0(バックエンドは 0 の持分を持たない)。checkDraft が blocked でないときだけ呼ぶ。 */
export function facilityRequest(draft: FacilityDraft): FormFacilityRequest {
  return {
    startDate: draft.startDate,
    endDate: draft.endDate,
    shares: draft.shares.map((row) => ({ organizationId: row.organizationId, amount: parseAmount(row.amount) ?? 0 })),
  }
}
