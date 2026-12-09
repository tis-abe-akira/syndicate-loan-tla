----------------------------- MODULE Formation -----------------------------
(***************************************************************************)
(* シンジケートの組成(ファシリティの組成と組成の稟議)のモデル。          *)
(*                                                                         *)
(* 元になる仕様(ddd-syndicate-loan):                                     *)
(*   UC-015 ファシリティを組成する                                         *)
(*   FR-020 参加の回答 / FR-040 謝絶 / FR-041 取下げ                       *)
(*                                                                         *)
(* 見たいこと:                                                             *)
(*   出資者の「参加の回答(応諾額)」の変更・見送りや、融資案件の取下げ・  *)
(*   謝絶が、組成や組成の稟議と前後したときに、FIXED になったファシリティ *)
(*   の持分が根拠を失わないか。                                            *)
(*                                                                         *)
(* 1 つの操作(ユースケースの確定や稟議の最終決裁)を 1 つのアクション   *)
(* として原子的に扱う。仕様は楽観的排他制御(BR-30)なので、操作どうしは *)
(* 直列化される。競合は「操作と操作のあいだ」に起きるものだけを見る。     *)
(***************************************************************************)
EXTENDS Naturals, FiniteSets

CONSTANTS
    Investors,            \* 出資者の集合(例: {i1, i2})
    MaxOffer,             \* 応諾できるコミットメント額の上限(小さな整数)
    MaxLead,              \* リード銀行自身のコミットメント額の上限
    \* --- 修正案のスイッチ(FALSE = 仕様どおり) ---
    FixParticipationLock, \* 組成の稟議の起案以降は参加の回答を変えさせず、起案時に応諾額で再検証する
    FixApprovalGuard      \* 謝絶・取下げの後に組成の稟議が承認されても FIXED にしない

VARIABLES
    dealStatus,   \* 融資案件の状態
    partStatus,   \* 出資者ごとの参加の回答
    offer,        \* 出資者ごとの応諾額(組成の目安)
    facStatus,    \* ファシリティの状態。NONE はまだ無い(または破棄した)
    share,        \* ファシリティのシェアパイ(出資者分)
    leadShare,    \* ファシリティのシェアパイ(リード銀行分)
    ringi         \* 組成の稟議の状態

vars == <<dealStatus, partStatus, offer, facStatus, share, leadShare, ringi>>

Terminal == {"WITHDRAWN", "DECLINED"}

TypeOK ==
    /\ dealStatus \in {"PREPARING", "FORMING", "FORMED"} \cup Terminal
    /\ partStatus \in [Investors -> {"INVITED", "ACCEPTED", "DECLINED"}]
    /\ offer \in [Investors -> 0..MaxOffer]
    /\ facStatus \in {"NONE", "DRAFT", "FIXED"}
    /\ share \in [Investors -> 0..MaxOffer]
    /\ leadShare \in 0..MaxLead
    /\ ringi \in {"NONE", "IN_REVIEW", "REJECTED", "REMANDED", "APPROVED", "VOID"}

RECURSIVE SumOver(_, _)
SumOver(f, S) == IF S = {} THEN 0
                 ELSE LET x == CHOOSE y \in S : TRUE IN f[x] + SumOver(f, S \ {x})

Commitment == SumOver(share, Investors) + leadShare   \* UC-015 BR-002

\* 持分が今の参加の回答で裏付けられているか(UC-015 A5 / BR-009)
SharesBacked(sh) ==
    \A i \in Investors :
        sh[i] > 0 => (partStatus[i] = "ACCEPTED" /\ sh[i] <= offer[i])

Init ==
    /\ dealStatus = "PREPARING"
    /\ partStatus = [i \in Investors |-> "INVITED"]
    /\ offer = [i \in Investors |-> 0]
    /\ facStatus = "NONE"
    /\ share = [i \in Investors |-> 0]
    /\ leadShare = 0
    /\ ringi = "NONE"

-----------------------------------------------------------------------------
(* 出資者が参加を回答する(応諾・応諾額の変更・見送り)。FR-020          *)
(* 仕様には「いつまで回答し直せるか」の定めがない。仕様どおりのモデルでは *)
(* 融資案件が終わっていなければいつでも回答し直せる。                      *)
AnswerParticipation(i, st, amt) ==
    /\ dealStatus \notin Terminal
    /\ FixParticipationLock => dealStatus = "PREPARING"
    /\ \/ st = "ACCEPTED" /\ amt \in 1..MaxOffer
       \/ st = "DECLINED" /\ amt = 0
    /\ <<partStatus[i], offer[i]>> # <<st, amt>>
    /\ partStatus' = [partStatus EXCEPT ![i] = st]
    /\ offer' = [offer EXCEPT ![i] = amt]
    /\ UNCHANGED <<dealStatus, facStatus, share, leadShare, ringi>>

(* リード銀行がファシリティを組成する、または組成中のものを直す。UC-015 *)
FormOrEdit(sh, lead) ==
    /\ dealStatus = "PREPARING"
    /\ facStatus \in {"NONE", "DRAFT"}
    /\ ringi \in {"NONE", "REJECTED", "REMANDED"}               \* A2: 稟議中は直せない
    /\ \E i \in Investors : partStatus[i] = "ACCEPTED"          \* A1
    /\ SharesBacked(sh)                                         \* A5
    /\ SumOver(sh, Investors) + lead > 0                        \* A5
    /\ facStatus' = "DRAFT"
    /\ share' = sh
    /\ leadShare' = lead
    /\ UNCHANGED <<dealStatus, partStatus, offer, ringi>>

(* 組成の稟議を起案する(UC-015 step 7 / A4 / A11)。                     *)
(* 仕様では、組成の確定(step 6)と起案(step 7)は別の操作で、あいだに   *)
(* 参加の回答が変わりうる(A8 で後日起案もできる)。                       *)
SubmitRingi ==
    /\ dealStatus = "PREPARING"
    /\ facStatus = "DRAFT"
    /\ ringi \in {"NONE", "REJECTED", "REMANDED"}
    /\ FixParticipationLock => SharesBacked(share)
    /\ ringi' = "IN_REVIEW"
    /\ dealStatus' = "FORMING"                                  \* BR-010
    /\ UNCHANGED <<partStatus, offer, facStatus, share, leadShare>>

(* 組成の稟議が最終決裁で承認される(BR-006)。                            *)
ApproveRingi ==
    /\ ringi = "IN_REVIEW"
    /\ IF FixApprovalGuard /\ dealStatus # "FORMING"
         THEN /\ ringi' = "VOID"
              /\ UNCHANGED <<dealStatus, facStatus>>
         ELSE /\ ringi' = "APPROVED"
              /\ facStatus' = "FIXED"
              /\ dealStatus' = IF dealStatus = "FORMING" THEN "FORMED" ELSE dealStatus
    /\ UNCHANGED <<partStatus, offer, share, leadShare>>

(* 否決・差し戻し。融資案件は組成準備中に戻る(BR-010)。                  *)
RejectOrRemandRingi ==
    /\ ringi = "IN_REVIEW"
    /\ ringi' \in {"REJECTED", "REMANDED"}
    /\ dealStatus' = IF dealStatus = "FORMING" THEN "PREPARING" ELSE dealStatus
    /\ UNCHANGED <<partStatus, offer, facStatus, share, leadShare>>

(* 借り手が申し込みを取り下げる。組成の稟議の起案前だけ(FR-041)。       *)
Withdraw ==
    /\ dealStatus = "PREPARING"
    /\ dealStatus' = "WITHDRAWN"
    /\ facStatus' = "NONE"                                      \* BR-010 で破棄
    /\ share' = [i \in Investors |-> 0]
    /\ leadShare' = 0
    /\ UNCHANGED <<partStatus, offer, ringi>>

(* リード銀行が融資案件を謝絶する。組成済みでなければできる(FR-040)。   *)
(* 組成中(組成の稟議が進行中)でも謝絶できる。                           *)
Decline ==
    /\ dealStatus \in {"PREPARING", "FORMING"}
    /\ dealStatus' = "DECLINED"
    /\ facStatus' = "NONE"                                      \* BR-010 で破棄
    /\ share' = [i \in Investors |-> 0]
    /\ leadShare' = 0
    /\ ringi' = IF FixApprovalGuard /\ ringi = "IN_REVIEW" THEN "VOID" ELSE ringi
    /\ UNCHANGED <<partStatus, offer>>

Next ==
    \/ \E i \in Investors, st \in {"ACCEPTED", "DECLINED"}, amt \in 0..MaxOffer :
          AnswerParticipation(i, st, amt)
    \/ \E sh \in [Investors -> 0..MaxOffer], lead \in 0..MaxLead : FormOrEdit(sh, lead)
    \/ SubmitRingi
    \/ ApproveRingi
    \/ RejectOrRemandRingi
    \/ Withdraw
    \/ Decline

Spec == Init /\ [][Next]_vars

-----------------------------------------------------------------------------
(* 不変条件                                                                *)

\* FIXED のファシリティは組成済みの融資案件にだけある(BR-006, BR-010)
Inv_FixedOnlyWhenFormed == facStatus = "FIXED" => dealStatus = "FORMED"

\* FIXED のファシリティの持分は、今の参加の回答(応諾額)で裏付けられている
Inv_FixedSharesBacked == facStatus = "FIXED" => SharesBacked(share)

\* 取下げ・謝絶の融資案件に、ファシリティも進行中の組成の稟議も残らない
\* (UC-015 Failure Postconditions)
Inv_TerminatedDealIsClean ==
    dealStatus \in Terminal => (facStatus = "NONE" /\ ringi # "IN_REVIEW")

\* FIXED のファシリティのコミットメント額は 0 より大きい
Inv_FixedHasCommitment == facStatus = "FIXED" => Commitment > 0

(* 行為の性質                                                              *)

\* FIXED のファシリティの持分は変わらない(BR-006)
Prop_FixedIsFrozen ==
    [][facStatus = "FIXED" =>
          (facStatus' = "FIXED" /\ share' = share /\ leadShare' = leadShare)]_vars

\* 取下げ・謝絶は終わりの状態で、元に戻らない
Prop_TerminalIsSticky ==
    [][(dealStatus \in Terminal) => (dealStatus' = dealStatus)]_vars

=============================================================================
