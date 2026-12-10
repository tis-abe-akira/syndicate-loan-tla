import type { ContributionView, DrawdownView, FacilityLendingView, ScheduleItemView } from '../api/client'

/** 参加金融機関ごとの、ファシリティの持分・ローンの持分・拠出の余地(持分 − ローン)。 */
export type LenderRoom = {
  organizationId: number
  organizationName: string
  facilityShare: number
  loanShare: number
  room: number
}

/** バックエンドは余地を送らないので、2 つのシェアパイから導く(Inv_LoanWithinFacility なら余地は 0 以上)。 */
export function lenderRooms(view: FacilityLendingView): LenderRoom[] {
  const loan = new Map((view.loan?.shares ?? []).map((s) => [s.organizationId, s.amount]))
  return view.facilityShares.map((s) => {
    const loanShare = loan.get(s.organizationId) ?? 0
    return {
      organizationId: s.organizationId,
      organizationName: s.organizationName,
      facilityShare: s.amount,
      loanShare,
      room: s.amount - loanShare,
    }
  })
}

/** 依頼中のドローダウン(ファシリティごとに 1 つまで、BR-007)。 */
export function requestedDrawdown(view: FacilityLendingView): DrawdownView | null {
  return view.drawdowns.find((d) => d.status === 'REQUESTED') ?? null
}

export type AnswerKind = Exclude<ContributionView['answer'], 'PENDING'>

/**
 * 回答の稟議に載せる拠出額(UC-017 A3)。応諾は依頼額そのもの、辞退は 0、増額は入力した額。
 * 増額の入力が読めなければ null。
 */
export function answerAmount(answer: AnswerKind, requested: number, increased: number | null): number | null {
  switch (answer) {
    case 'ACCEPTED':
      return requested
    case 'DECLINED':
      return 0
    case 'INCREASED':
      return increased
  }
}

export type RespecifyTotals = {
  /** 変えない参加金融機関の確定額の合計。 */
  kept: number
  /** 変える参加金融機関の新しい依頼額の合計。 */
  changed: number
  total: number
  amount: number
  /** total = 引き出す額(FixRespecify の要件)。 */
  matches: boolean
}

/** 指定し直しの検算: 変えない参加金融機関の確定額 + 変える参加金融機関の新しい依頼額 = 引き出す額(F-3)。 */
export function respecifyTotals(drawdown: DrawdownView, changes: ReadonlyMap<number, number>): RespecifyTotals {
  const kept = drawdown.contributions
    .filter((c) => !changes.has(c.organizationId))
    .reduce((sum, c) => sum + (c.answeredAmount ?? 0), 0)
  const changed = [...changes.values()].reduce((sum, v) => sum + v, 0)
  return { kept, changed, total: kept + changed, amount: drawdown.amount, matches: kept + changed === drawdown.amount }
}

export type RowState = 'paid' | 'overdue' | 'due' | 'upcoming'

/** 返済予定表の行の状態。延滞はバックエンドの判定(overdue)に従い、返済日前かどうかだけを今日から導く。 */
export function rowState(item: ScheduleItemView, today: string): RowState {
  if (item.paid) return 'paid'
  if (item.overdue) return 'overdue'
  return item.dueDate > today ? 'upcoming' : 'due'
}

/**
 * 回答の稟議を起案できない理由(バックエンドの canDraft が false のとき)。回答が確定済みか、
 * 今の版への稟議が判断待ちか。どちらも押せばバックエンドが F-4 の修正のガードで拒む。
 */
export function draftBlockReason(contribution: ContributionView): string | null {
  if (contribution.canDraft) return null
  return contribution.answer === 'PENDING' ? '今の版への稟議が判断待ち' : '回答は確定済み'
}

/** 参加金融機関ごとの色の番号(1 始まり)。ファシリティの持分の並びで決め、ローンや拠出でも同じ組織は同じ色。 */
export function lenderSeries(view: FacilityLendingView): Map<number, number> {
  return new Map(view.facilityShares.map((s, i) => [s.organizationId, i + 1]))
}
