/**
 * TLA+ の発見事項 F-1〜F-6(リポジトリのルートの README 第 4 節)と、その修正がバックエンドで返すエラーコード。
 *
 * コードと発見事項の対応は、backend の TlcCounterexampleApiTest が各 F-n のテストで確かめるエラーコードと、
 * ErrorCode.java のコメントから導いた。表にないコードは、発見事項と関係のないガード(バッジを出さない)。
 */
export type FindingId = 'F-1' | 'F-2' | 'F-3' | 'F-4' | 'F-5' | 'F-6'

export type Finding = {
  id: FindingId
  area: '組成' | 'ドローダウン' | '返済'
  title: string
  /** 仕様どおりだと何が起きるか(TLC の反例の要約)。 */
  problem: string
  /** 修正案の名前(spec の Fix* 定数)と中身。バックエンドはこの修正版を実装している。 */
  fixName: string
  fix: string
  /** 反例を出す TLC の検査。 */
  check: string
}

export const FINDINGS: Readonly<Record<FindingId, Finding>> = {
  'F-1': {
    id: 'F-1',
    area: '組成',
    title: 'FIXED の後に参加を見送れる',
    problem: 'FIXED の後に出資者が参加を見送れて、FIXED の持分が裏付けを失う。',
    fixName: 'FixParticipationLock',
    fix: '組成の稟議を起案した後(組成中・組成済み)は、参加の回答を変えさせない。稟議を起案するときに、持分を今の応諾額で検証し直す。',
    check: 'Formation_BugParticipation',
  },
  'F-2': {
    id: 'F-2',
    area: '組成',
    title: '謝絶と組成の稟議の承認がすれ違う',
    problem: '組成の稟議の進行中に謝絶すると、後の承認で、謝絶済みの案件に FIXED のファシリティができる。',
    fixName: 'FixApprovalGuard',
    fix: '謝絶したら、進行中の組成の稟議を無効にする。承認を受けたら、融資案件が組成中であることを確かめてから FIXED にする。',
    check: 'Formation_BugDecline',
  },
  'F-3': {
    id: 'F-3',
    area: 'ドローダウン',
    title: '増額で拠出が超過すると、取消しか道がない',
    problem: '「増額」で拠出の合計が引き出す額を超えると、実行も指定し直しもできず、取り消すしかない。',
    fixName: 'FixRespecify',
    fix: '指定し直しの条件を「合計が引き出す額と違う」に広げる。指定し直した後は「変えない参加金融機関の確定額 + 変える参加金融機関の新しい依頼額 = 引き出す額」を要件にする。',
    check: 'Drawdown_BugExcess',
  },
  'F-4': {
    id: 'F-4',
    area: 'ドローダウン',
    title: '回答の稟議が否決・差し戻しされると、回答の道が閉じる',
    problem: '回答の稟議が否決・差し戻しされると、その参加金融機関は二度と回答できず、ドローダウンは取り消すしかない。',
    fixName: 'FixRejectedAnswer',
    fix: '否決は「この拠出はしない」と決めたとみなし、辞退で確定する。差し戻しは、同じ依頼額の版で修正して起案し直せる。',
    check: 'Drawdown_BugRejected',
  },
  'F-5': {
    id: 'F-5',
    area: '返済',
    title: '最終回を先に払うと「完済」になり、残った利息が記録できない',
    problem: '入金の行を自由な順で選べるため、バレット返済の最終回を先に払うと、利息の行を残したまま完済になる。残った行はローンのシェアパイ(合計 0)で按分できず、永久に記録できない。',
    fixName: 'FixPayInOrder',
    fix: '入金は、同じドローダウンの返済日の古い行から順に記録する。各ドローダウンの最後の行が元本を必ず含むので、「元本の残高 0 ならすべての行が入金済み」が成り立つ。',
    check: 'Repayment_BugCompleted / Repayment_BugStranded',
  },
  'F-6': {
    id: 'F-6',
    area: '返済',
    title: '初回の入金前の延滞を把握できない',
    problem: '初回の入金前(DRAFT)に返済日を過ぎても、状態遷移に DRAFT → OVERDUE がなく、遅延として把握されない。最初の返済から払わない借り手を取りこぼす。',
    fixName: 'FixOverdue',
    fix: 'DRAFT → OVERDUE の遷移を足す。',
    check: 'Repayment_BugOverdue',
  },
}

/** エラーコード → 発見事項。修正版のガードが拒んだ理由を、どの発見事項から来たかに結びつける。 */
export const FINDING_BY_CODE: Readonly<Record<string, FindingId>> = {
  // F-1: 起案後の回答の変更、起案時の持分の再検証
  PARTICIPATION_LOCKED: 'F-1',
  SHARES_NOT_BACKED: 'F-1',
  // F-2: 謝絶で無効になった組成の稟議は承認できない
  FORMATION_APPROVAL_VOIDED: 'F-2',
  // F-3: 合計が引き出す額と違えば指定し直す。指定し直した後の合計は引き出す額に合わせる
  CONTRIBUTIONS_DO_NOT_MATCH_AMOUNT: 'F-3',
  CONTRIBUTIONS_MATCH_AMOUNT: 'F-3',
  RESPECIFIED_TOTAL_MISMATCH: 'F-3',
  // F-4: 否決は辞退で確定し、差し戻しは同じ版で起案し直す
  ANSWER_ALREADY_CONFIRMED: 'F-4',
  APPROVAL_IN_PROGRESS: 'F-4',
  REVISION_MISMATCH: 'F-4',
  // F-5: 古い行から順に入金を記録する
  EARLIER_ROW_UNPAID: 'F-5',
}

export function findingForCode(code: string | null): Finding | null {
  if (code === null) return null
  const id = FINDING_BY_CODE[code]
  return id === undefined ? null : FINDINGS[id]
}
