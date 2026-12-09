------------------------------ MODULE Drawdown ------------------------------
(***************************************************************************)
(* ドローダウン(依頼・拠出の回答・稟議・実行・取消)のモデル。            *)
(*                                                                         *)
(* 元になる仕様(ddd-syndicate-loan):                                     *)
(*   UC-016 ドローダウンを依頼する                                         *)
(*   UC-017 ドローダウンへの拠出を回答する(応諾・辞退・増額、稟議で確定) *)
(*   UC-018 ドローダウンを実行する(依頼額の指定し直し・取消)             *)
(*   ADR-001 ローンのシェアパイ(複数回のドローダウン、回転型)           *)
(*                                                                         *)
(* ファシリティは FIXED で、持分(FacShare)は変わらない前提から始める。  *)
(* 返済は「ローンのシェアパイで按分して元本を減らす」ことだけを抽象化して *)
(* 入れる(利用可能額と拠出の余地が戻ることを表すため)。                  *)
(*                                                                         *)
(* 金額は小さな整数、日付は 0..MaxDay の整数で表す。                      *)
(***************************************************************************)
EXTENDS Naturals, FiniteSets

CONSTANTS
    FacShares,        \* 参加金融機関ごとのファシリティの持分(例: <<2, 1>>)
    MaxDay,           \* 時間の範囲
    MaxDrawdowns,     \* 依頼できるドローダウンの数(状態空間を有限にする)
    MaxRespecify,     \* 1 つのドローダウンで依頼額を指定し直せる回数
    \* --- 仕様どおりの設計判断(ミューテーション用) ---
    CheckRevision,    \* 回答の稟議の承認時に依頼額の版を確かめる(UC-017 BR-005)
    \* --- 修正案のスイッチ(FALSE = 仕様どおり) ---
    FixRespecify,     \* 拠出の合計が「足りない」だけでなく「超える」ときも指定し直せ、合計を引き出す額に合わせる
    FixRejectedAnswer \* 回答の稟議が否決されたら辞退として確定し、差し戻しは再申請できる

\* .cfg ではタプルを書けないので、検査に使う持分をここに置き、.cfg で FacShares <- SmallShares とする
SmallShares == <<2, 1>>      \* 参加金融機関 1 の持分 2、参加金融機関 2 の持分 1(コミットメント額 3)

Lenders == DOMAIN FacShares
Ringi == [dd : Nat, l : Lenders, rev : Nat, ans : {"ACCEPTED", "DECLINED", "INCREASED"},
          amt : Nat, st : {"IN_REVIEW", "REJECTED", "REMANDED"}]

VARIABLES
    today,
    loan,       \* ローンのシェアパイ
    ddId,       \* いまのドローダウンの通し番号
    ddStatus,   \* NONE / REQUESTED / EXECUTED / CANCELLED
    ddAmount,   \* 引き出す額
    ddExecDay,  \* 実行日
    req,        \* 拠出の依頼額
    rev,        \* 依頼額の版
    answer,     \* 回答(PENDING は未回答)
    contrib,    \* 確定した拠出額
    confRev,    \* 回答を確定させた稟議の版(検査用)
    ringis,     \* 判断待ち・否決・差し戻しの回答の稟議
    respecified \* いまのドローダウンで指定し直した回数

vars == <<today, loan, ddId, ddStatus, ddAmount, ddExecDay, req, rev, answer,
          contrib, confRev, ringis, respecified>>

RECURSIVE SumOver(_, _)
SumOver(f, S) == IF S = {} THEN 0
                 ELSE LET x == CHOOSE y \in S : TRUE IN f[x] + SumOver(f, S \ {x})
Sum(f) == SumOver(f, DOMAIN f)

Commitment == Sum(FacShares)
Available  == Commitment - Sum(loan)             \* UC-016 BR-001(回転型)
Room(l)    == FacShares[l] - loan[l]             \* UC-016 BR-002(拠出の余地)
MaxAmt     == Commitment

\* 引き出す額 amt を、各参加金融機関の余地の範囲で分ける分け方
\* (按分 UC-016 BR-005 と、担当者による指定 A6 の両方を含む)
Splits(amt) == { r \in [Lenders -> 0..amt] :
                    Sum(r) = amt /\ \A l \in Lenders : r[l] <= Room(l) }

\* 最大剰余方式の按分が満たす性質(EX-05): 合計は x、各値は正確な値の切り捨て以上・切り上げ以下
Prorations(pie, x) ==
    { d \in [Lenders -> 0..x] :
        /\ Sum(d) = x
        /\ \A l \in Lenders :
              /\ d[l] * Sum(pie) >= x * pie[l] - (Sum(pie) - 1)
              /\ d[l] * Sum(pie) <= x * pie[l] + (Sum(pie) - 1) }

AllAnswered == \A l \in Lenders : answer[l] # "PENDING"
SumContrib  == Sum(contrib)

TypeOK ==
    /\ today \in 0..MaxDay
    /\ loan \in [Lenders -> 0..MaxAmt]
    /\ ddId \in 0..MaxDrawdowns
    /\ ddStatus \in {"NONE", "REQUESTED", "EXECUTED", "CANCELLED"}
    /\ ddAmount \in 0..MaxAmt
    /\ ddExecDay \in 0..MaxDay
    /\ req \in [Lenders -> 0..MaxAmt]
    /\ rev \in [Lenders -> Nat]
    /\ answer \in [Lenders -> {"NONE", "PENDING", "ACCEPTED", "DECLINED", "INCREASED"}]
    /\ contrib \in [Lenders -> 0..MaxAmt]
    /\ confRev \in [Lenders -> Nat]
    /\ ringis \subseteq Ringi
    /\ respecified \in 0..MaxRespecify

Init ==
    /\ today = 0
    /\ loan = [l \in Lenders |-> 0]
    /\ ddId = 0
    /\ ddStatus = "NONE"
    /\ ddAmount = 0
    /\ ddExecDay = 0
    /\ req = [l \in Lenders |-> 0]
    /\ rev = [l \in Lenders |-> 0]
    /\ answer = [l \in Lenders |-> "NONE"]
    /\ contrib = [l \in Lenders |-> 0]
    /\ confRev = [l \in Lenders |-> 0]
    /\ ringis = {}
    /\ respecified = 0

-----------------------------------------------------------------------------
(* UC-016: ドローダウンを依頼する                                          *)
Request(amt, day, r) ==
    /\ ddStatus \in {"NONE", "EXECUTED", "CANCELLED"}   \* BR-007: 依頼中は一つ
    /\ ddId < MaxDrawdowns
    /\ amt \in 1..Available                             \* BR-003
    /\ day \in today..MaxDay                            \* BR-004
    /\ r \in Splits(amt)                                \* BR-006 / A6
    /\ ddId' = ddId + 1
    /\ ddStatus' = "REQUESTED"
    /\ ddAmount' = amt
    /\ ddExecDay' = day
    /\ req' = r
    /\ rev' = [l \in Lenders |-> 1]
    /\ answer' = [l \in Lenders |-> "PENDING"]
    /\ contrib' = [l \in Lenders |-> 0]
    /\ confRev' = [l \in Lenders |-> 0]
    /\ respecified' = 0
    \* 前のドローダウンの否決・差し戻しの記録は、もう判断に使わないので落とす(状態空間を小さくするため)。
    \* 判断待ちの稟議は残す(取消・実行の後に承認されても確定しないことを検査するため)。
    /\ ringis' = { g \in ringis : g.st = "IN_REVIEW" }
    /\ UNCHANGED <<today, loan>>

(* いまの依頼額の版に対する回答の稟議                                      *)
CurrentRingis(l) == { g \in ringis : g.dd = ddId /\ g.l = l /\ g.rev = rev[l] }

CanDraft(l) ==
    /\ ddStatus = "REQUESTED"
    /\ answer[l] = "PENDING"
    /\ IF FixRejectedAnswer
         THEN \A g \in CurrentRingis(l) : g.st = "REMANDED"     \* 差し戻しは再申請できる
         ELSE CurrentRingis(l) = {}                            \* A1 / A5 / BR-003

ValidAnswer(l, ans, amt) ==
    /\ amt <= Room(l)                                           \* BR-002
    /\ \/ ans = "ACCEPTED"  /\ amt = req[l]                     \* BR-001
       \/ ans = "DECLINED"  /\ amt = 0
       \/ ans = "INCREASED" /\ amt > req[l]

(* UC-017: 回答の稟議を起案する                                            *)
DraftAnswer(l, ans, amt) ==
    /\ CanDraft(l)
    /\ ValidAnswer(l, ans, amt)
    /\ ringis' = (ringis \ CurrentRingis(l)) \cup
                 {[dd |-> ddId, l |-> l, rev |-> rev[l], ans |-> ans, amt |-> amt,
                   st |-> "IN_REVIEW"]}
    /\ UNCHANGED <<today, loan, ddId, ddStatus, ddAmount, ddExecDay, req, rev,
                   answer, contrib, confRev, respecified>>

IsCurrent(g) ==
    /\ g.dd = ddId
    /\ ddStatus = "REQUESTED"
    /\ CheckRevision => g.rev = rev[g.l]
    /\ answer[g.l] = "PENDING"

(* 回答の稟議の最終決裁(承認)。BR-003 / BR-005                           *)
ApproveAnswer(g) ==
    /\ g \in ringis /\ g.st = "IN_REVIEW"
    /\ ringis' = ringis \ {g}
    /\ IF IsCurrent(g)
         THEN /\ answer' = [answer EXCEPT ![g.l] = g.ans]
              /\ contrib' = [contrib EXCEPT ![g.l] = g.amt]
              /\ confRev' = [confRev EXCEPT ![g.l] = g.rev]
         ELSE UNCHANGED <<answer, contrib, confRev>>       \* 取消・実行・版の変更の後は確定しない
    /\ UNCHANGED <<today, loan, ddId, ddStatus, ddAmount, ddExecDay, req, rev, respecified>>

(* 回答の稟議の否決                                                        *)
RejectAnswer(g) ==
    /\ g \in ringis /\ g.st = "IN_REVIEW"
    /\ IF FixRejectedAnswer /\ IsCurrent(g)
         THEN /\ ringis' = ringis \ {g}                   \* 否決 = 拠出しないと決めた、として辞退で確定
              /\ answer' = [answer EXCEPT ![g.l] = "DECLINED"]
              /\ contrib' = [contrib EXCEPT ![g.l] = 0]
              /\ confRev' = [confRev EXCEPT ![g.l] = g.rev]
         ELSE /\ ringis' = (ringis \ {g}) \cup {[g EXCEPT !.st = "REJECTED"]}
              /\ UNCHANGED <<answer, contrib, confRev>>
    /\ UNCHANGED <<today, loan, ddId, ddStatus, ddAmount, ddExecDay, req, rev, respecified>>

(* 回答の稟議の差し戻し                                                    *)
RemandAnswer(g) ==
    /\ g \in ringis /\ g.st = "IN_REVIEW"
    /\ ringis' = (ringis \ {g}) \cup {[g EXCEPT !.st = "REMANDED"]}
    /\ UNCHANGED <<today, loan, ddId, ddStatus, ddAmount, ddExecDay, req, rev,
                   answer, contrib, confRev, respecified>>

(* UC-018 A2: 拠出の合計が足りず、依頼額を指定し直す                       *)
RespecifyTrigger ==
    IF FixRespecify THEN SumContrib # ddAmount ELSE SumContrib < ddAmount

Respecify(changed, newReq) ==
    /\ ddStatus = "REQUESTED"
    /\ AllAnswered                                          \* A1 の後に A2
    /\ RespecifyTrigger
    /\ respecified < MaxRespecify
    /\ changed # {}
    /\ \A l \in Lenders \ changed : newReq[l] = req[l]
    /\ \A l \in changed : newReq[l] <= Room(l)
    /\ IF FixRespecify
         THEN \* 変えない参加金融機関の確定額と、変える参加金融機関の新しい依頼額の合計 = 引き出す額
              SumOver(contrib, Lenders \ changed) + SumOver(newReq, changed) = ddAmount
         ELSE \A l \in changed : newReq[l] >= req[l]       \* 「増やすよう指定し直す」
    /\ req' = newReq
    /\ rev' = [l \in Lenders |-> IF l \in changed THEN rev[l] + 1 ELSE rev[l]]
    /\ answer' = [l \in Lenders |-> IF l \in changed THEN "PENDING" ELSE answer[l]]
    /\ contrib' = [l \in Lenders |-> IF l \in changed THEN 0 ELSE contrib[l]]
    /\ respecified' = respecified + 1
    /\ UNCHANGED <<today, loan, ddId, ddStatus, ddAmount, ddExecDay, confRev, ringis>>

(* UC-018: 実行する                                                        *)
Execute ==
    /\ ddStatus = "REQUESTED"
    /\ today = ddExecDay                                    \* BR-002
    /\ AllAnswered /\ SumContrib = ddAmount                 \* BR-001
    /\ loan' = [l \in Lenders |-> loan[l] + contrib[l]]     \* BR-004
    /\ ddStatus' = "EXECUTED"
    /\ UNCHANGED <<today, ddId, ddAmount, ddExecDay, req, rev, answer, contrib,
                   confRev, ringis, respecified>>

(* UC-018 A3 / A5 / A6 / BR-010: 取り消す(実行前ならいつでも)            *)
Cancel ==
    /\ ddStatus = "REQUESTED"
    /\ ddStatus' = "CANCELLED"
    /\ UNCHANGED <<today, loan, ddId, ddAmount, ddExecDay, req, rev, answer, contrib,
                   confRev, ringis, respecified>>

(* UC-019 の抽象: 元本を返済し、ローンのシェアパイで按分して減らす         *)
RepayPrincipal(x, d) ==
    /\ x \in 1..Sum(loan)
    /\ d \in Prorations(loan, x)
    /\ loan' = [l \in Lenders |-> loan[l] - d[l]]
    /\ UNCHANGED <<today, ddId, ddStatus, ddAmount, ddExecDay, req, rev, answer,
                   contrib, confRev, ringis, respecified>>

Tick ==
    /\ today < MaxDay
    /\ today' = today + 1
    /\ UNCHANGED <<loan, ddId, ddStatus, ddAmount, ddExecDay, req, rev, answer,
                   contrib, confRev, ringis, respecified>>

Next ==
    \/ \E amt \in 1..MaxAmt, day \in 0..MaxDay, r \in [Lenders -> 0..MaxAmt] :
          Request(amt, day, r)
    \/ \E l \in Lenders, ans \in {"ACCEPTED", "DECLINED", "INCREASED"}, amt \in 0..MaxAmt :
          DraftAnswer(l, ans, amt)
    \/ \E g \in ringis : ApproveAnswer(g)
    \/ \E g \in ringis : RejectAnswer(g)
    \/ \E g \in ringis : RemandAnswer(g)
    \/ \E changed \in SUBSET Lenders, newReq \in [Lenders -> 0..MaxAmt] :
          Respecify(changed, newReq)
    \/ Execute
    \/ Cancel
    \/ \E x \in 1..MaxAmt, d \in [Lenders -> 0..MaxAmt] : RepayPrincipal(x, d)
    \/ Tick

Spec == Init /\ [][Next]_vars

-----------------------------------------------------------------------------
(* 不変条件                                                                *)

\* 各参加金融機関のローンの持分は、ファシリティの持分を超えない(UC-016 BR-002, UC-018 BR-004)
Inv_LoanWithinFacility == \A l \in Lenders : loan[l] <= FacShares[l]

\* 確定した回答は、いまの依頼額の版への回答である(UC-017 BR-005)
Inv_ConfirmedIsCurrentRevision ==
    ddStatus = "REQUESTED" =>
        \A l \in Lenders : answer[l] \notin {"PENDING", "NONE"} => confRev[l] = rev[l]

\* 回答がそろったドローダウンには、取消のほかに先へ進む道がある:
\* 実行できる(合計 = 引き出す額)か、依頼額を指定し直せる(UC-018 BR-001 / A2)
Inv_AnsweredDrawdownCanProceed ==
    (ddStatus = "REQUESTED" /\ AllAnswered) =>
        (SumContrib = ddAmount \/ RespecifyTrigger)

\* 未回答の参加金融機関は、まだ回答できるか、判断待ちの稟議を持つ
\* (そうでなければ、そのドローダウンは取り消すしかない)
Inv_PendingCanBeAnswered ==
    ddStatus = "REQUESTED" =>
        \A l \in Lenders :
            answer[l] = "PENDING" =>
                (CanDraft(l) \/ \E g \in CurrentRingis(l) : g.st = "IN_REVIEW")

=============================================================================
