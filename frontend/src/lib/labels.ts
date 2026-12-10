import type {
  ContributionApprovalView,
  ContributionView,
  DealStatus,
  DrawdownView,
  FacilityView,
  FormationApprovalView,
  LoanView,
  OrganizationKind,
  ParticipantView,
} from '../api/client'

/**
 * 状態の値の、画面での名前と色の調子。値の型は OpenAPI から取るので、バックエンドに値が増えると
 * ここが型エラーになって書き足しを求める。
 */
export type Tone = 'neutral' | 'progress' | 'good' | 'bad' | 'muted'
export type StatusLabel = { label: string; tone: Tone }

export const DEAL_STATUS: Record<DealStatus, StatusLabel> = {
  PREPARING: { label: '組成準備中', tone: 'neutral' },
  FORMING: { label: '組成中', tone: 'progress' },
  FORMED: { label: '組成済み', tone: 'good' },
  WITHDRAWN: { label: '取下げ', tone: 'muted' },
  DECLINED: { label: '謝絶', tone: 'bad' },
}

/** 融資案件の状態の並び(Formation.tla の dealStatus)。取下げ・謝絶は終わりの状態。 */
export const DEAL_MAIN_PATH: readonly DealStatus[] = ['PREPARING', 'FORMING', 'FORMED']
export const DEAL_TERMINALS: readonly DealStatus[] = ['WITHDRAWN', 'DECLINED']

export const PARTICIPATION_STATUS: Record<ParticipantView['status'], StatusLabel> = {
  INVITED: { label: '招待中', tone: 'progress' },
  ACCEPTED: { label: '応諾', tone: 'good' },
  DECLINED: { label: '見送り', tone: 'muted' },
}

export const PARTICIPANT_ROLE: Record<ParticipantView['role'], string> = {
  LEAD_ARRANGER: 'リード銀行',
  INVESTOR: '出資者',
}

export const FACILITY_STATUS: Record<FacilityView['status'], StatusLabel> = {
  DRAFT: { label: '下書き', tone: 'neutral' },
  FIXED: { label: 'FIXED(確定)', tone: 'good' },
}

export const FORMATION_APPROVAL_STATUS: Record<FormationApprovalView['status'], StatusLabel> = {
  IN_REVIEW: { label: '判断待ち', tone: 'progress' },
  APPROVED: { label: '承認', tone: 'good' },
  REJECTED: { label: '否決', tone: 'bad' },
  REMANDED: { label: '差し戻し', tone: 'neutral' },
  VOID: { label: '無効', tone: 'muted' },
}

export const CONTRIBUTION_APPROVAL_STATUS: Record<ContributionApprovalView['status'], StatusLabel> = {
  IN_REVIEW: { label: '判断待ち', tone: 'progress' },
  APPROVED: { label: '承認', tone: 'good' },
  REJECTED: { label: '否決', tone: 'bad' },
  REMANDED: { label: '差し戻し', tone: 'neutral' },
}

export const CONTRIBUTION_ANSWER: Record<ContributionView['answer'], StatusLabel> = {
  PENDING: { label: '未回答', tone: 'progress' },
  ACCEPTED: { label: '応諾', tone: 'good' },
  DECLINED: { label: '辞退', tone: 'muted' },
  INCREASED: { label: '増額', tone: 'good' },
}

export const DRAWDOWN_STATUS: Record<DrawdownView['status'], StatusLabel> = {
  REQUESTED: { label: '依頼中', tone: 'progress' },
  EXECUTED: { label: '実行済み', tone: 'good' },
  CANCELLED: { label: '取消', tone: 'muted' },
}

export const LOAN_STATUS: Record<LoanView['status'], StatusLabel> = {
  DRAFT: { label: '初回入金前', tone: 'neutral' },
  ACTIVE: { label: '返済中', tone: 'good' },
  OVERDUE: { label: '延滞', tone: 'bad' },
  COMPLETED: { label: '完済', tone: 'muted' },
}

export const REPAYMENT_METHOD: Record<DrawdownView['repaymentMethod'], string> = {
  EQUAL_INSTALLMENT: '元利均等',
  BULLET_PAYMENT: 'バレット(期日一括)',
}

export const ORGANIZATION_KIND: Record<OrganizationKind, string> = {
  BORROWER: '借り手',
  FINANCIAL_INSTITUTION: '金融機関',
}

export type StripStep = { status: DealStatus; state: 'done' | 'current' | 'todo' | 'skipped' }

/**
 * 融資案件の状態の帯。主な道(準備中 → 組成中 → 組成済み)は、今の状態より前を done、今を current にする。
 * 終わりの状態(取下げ・謝絶)にいるときは、主な道を skipped にし、その終わりの状態だけを current にする。
 */
export function dealStrip(status: DealStatus): { path: StripStep[]; terminals: StripStep[] } {
  const terminal = DEAL_TERMINALS.includes(status)
  const at = DEAL_MAIN_PATH.indexOf(status)
  return {
    path: DEAL_MAIN_PATH.map((s, i) => ({
      status: s,
      state: terminal ? 'skipped' : i < at ? 'done' : i === at ? 'current' : 'todo',
    })),
    terminals: DEAL_TERMINALS.map((s) => ({ status: s, state: s === status ? 'current' : 'todo' })),
  }
}
