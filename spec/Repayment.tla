----------------------------- MODULE Repayment -----------------------------
(***************************************************************************)
(* 返済(返済予定表・入金の記録・ローンの状態)のモデル。                  *)
(*                                                                         *)
(* 元になる仕様(ddd-syndicate-loan):                                     *)
(*   UC-018 ドローダウンを実行する(返済予定表 BR-005〜BR-009)            *)
(*   UC-019 返済の入金を記録する(行ごとの入金、ローンのシェアパイで按分) *)
(*   brief/03 BR-22 ローンの状態遷移、brief/05 EX-06(持分 0 では按分不可) *)
(*                                                                         *)
(* ドローダウンの依頼・回答は Drawdown.tla で見たので、ここでは           *)
(* 「余地の範囲の拠出で実行される」ことだけを残す。                        *)
(* 利息の額は計算せず、各行 1 とする(年利 > 0 の場合を表す)。           *)
(***************************************************************************)
EXTENDS Naturals, FiniteSets

CONSTANTS
    FacShares,      \* 参加金融機関ごとのファシリティの持分
    MaxDay,
    MaxDrawdowns,
    Terms,          \* 返済期間(月数)の候補
    \* --- 修正案のスイッチ(FALSE = 仕様どおり) ---
    FixPayInOrder,  \* 入金は、同じドローダウンの返済日の古い行から順に記録する
    FixOverdue      \* 初回の入金の前(DRAFT)でも、返済日を過ぎた行があれば遅延にする

SmallShares == <<2, 1>>

Lenders == DOMAIN FacShares
Methods == {"EQUAL_INSTALLMENT", "BULLET_PAYMENT"}

VARIABLES today, loan, rows, nextDd, loanStatus

vars == <<today, loan, rows, nextDd, loanStatus>>

RECURSIVE SumOver(_, _)
SumOver(f, S) == IF S = {} THEN 0
                 ELSE LET x == CHOOSE y \in S : TRUE IN f[x] + SumOver(f, S \ {x})
Sum(f) == SumOver(f, DOMAIN f)

RECURSIVE SumPrin(_)
SumPrin(S) == IF S = {} THEN 0
              ELSE LET r == CHOOSE y \in S : TRUE IN r.prin + SumPrin(S \ {r})

Commitment == Sum(FacShares)
Available  == Commitment - Sum(loan)
Room(l)    == FacShares[l] - loan[l]

Splits(amt) == { r \in [Lenders -> 0..amt] :
                    Sum(r) = amt /\ \A l \in Lenders : r[l] <= Room(l) }

Prorations(pie, x) ==
    { d \in [Lenders -> 0..x] :
        /\ Sum(d) = x
        /\ \A l \in Lenders :
              /\ d[l] * Sum(pie) >= x * pie[l] - (Sum(pie) - 1)
              /\ d[l] * Sum(pie) <= x * pie[l] + (Sum(pie) - 1) }

Zero == [l \in Lenders |-> 0]

\* 返済予定表の行(BR-005 / BR-006 を、金額の形だけ残して抽象化)
\*   バレット返済: 毎回は利息だけ、最終回に元本の全額
\*   元利均等返済: 元本を回数で分け、最終回に残りの全額
Schedule(dd, amt, method, n) ==
    { [dd |-> dd, k |-> k, due |-> today + k, int |-> 1, paid |-> FALSE,
       prin |-> IF method = "BULLET_PAYMENT"
                  THEN (IF k = n THEN amt ELSE 0)
                  ELSE (IF k = n THEN amt - (n - 1) * (amt \div n) ELSE amt \div n)]
      : k \in 1..n }

Unpaid     == { r \in rows : ~r.paid }
Overdue    == { r \in Unpaid : r.due < today }
HasOverdue == Overdue # {}

TypeOK ==
    /\ today \in 0..MaxDay
    /\ loan \in [Lenders -> 0..Commitment]
    /\ nextDd \in 0..MaxDrawdowns
    /\ loanStatus \in {"NONE", "DRAFT", "ACTIVE", "OVERDUE", "COMPLETED"}

Init ==
    /\ today = 0
    /\ loan = Zero
    /\ rows = {}
    /\ nextDd = 0
    /\ loanStatus = "NONE"

-----------------------------------------------------------------------------
(* UC-018: ドローダウンを実行し、返済予定表を作る                          *)
ExecuteDrawdown(amt, c, method, n) ==
    /\ nextDd < MaxDrawdowns
    /\ amt \in 1..Available
    /\ c \in Splits(amt)
    /\ method = "EQUAL_INSTALLMENT" => amt >= n   \* 元利均等で各回の元本が 0 になる極小額は除く(実務上ありえない)
    /\ loan' = [l \in Lenders |-> loan[l] + c[l]]
    /\ rows' = rows \cup Schedule(nextDd + 1, amt, method, n)
    /\ nextDd' = nextDd + 1
    /\ loanStatus' = CASE loanStatus = "NONE"      -> "DRAFT"
                       [] loanStatus = "COMPLETED" -> "ACTIVE"    \* UC-018 BR-009
                       [] OTHER                    -> loanStatus
    /\ UNCHANGED today

(* 入金を記録できる行(UC-019 step 2 / BR-002)                            *)
Recordable(r) ==
    /\ r \in Unpaid
    /\ r.due <= today
    /\ FixPayInOrder =>
          \A o \in Unpaid : (o.dd = r.dd /\ o # r) => o.due > r.due

(* UC-019: 入金を記録する。元本と利息をローンのシェアパイで按分する       *)
(* 持分の合計が 0 のときは按分できない(EX-06)ので、記録できない。       *)
RecordPayment(r, dp, di) ==
    /\ Recordable(r)
    /\ Sum(loan) > 0                                            \* EX-06
    /\ dp \in (IF r.prin > 0 THEN Prorations(loan, r.prin) ELSE {Zero})
    /\ di \in Prorations(loan, r.int)                           \* 利息の配分(記録だけ)
    /\ loan' = [l \in Lenders |-> loan[l] - dp[l]]              \* BR-005
    /\ rows' = (rows \ {r}) \cup {[r EXCEPT !.paid = TRUE]}
    /\ LET stillOverdue == { o \in Overdue : o # r } IN
       loanStatus' =                                            \* BR-006
          IF Sum(loan') = 0 THEN "COMPLETED"
          ELSE IF loanStatus = "OVERDUE" /\ stillOverdue # {} THEN "OVERDUE"
          ELSE "ACTIVE"
    /\ UNCHANGED <<today, nextDd>>

(* FR-017 / BR-22: 返済日を過ぎても入金のないローンを遅延にする           *)
MarkOverdue ==
    /\ HasOverdue
    /\ loanStatus \in (IF FixOverdue THEN {"DRAFT", "ACTIVE"} ELSE {"ACTIVE"})
    /\ loanStatus' = "OVERDUE"
    /\ UNCHANGED <<today, loan, rows, nextDd>>

Tick ==
    /\ today < MaxDay
    /\ today' = today + 1
    /\ UNCHANGED <<loan, rows, nextDd, loanStatus>>

Next ==
    \/ \E amt \in 1..Commitment, c \in [Lenders -> 0..Commitment],
          m \in Methods, n \in Terms : ExecuteDrawdown(amt, c, m, n)
    \/ \E r \in rows, dp \in [Lenders -> 0..Commitment], di \in [Lenders -> 0..1] :
          RecordPayment(r, dp, di)
    \/ MarkOverdue
    \/ Tick

Spec == Init /\ [][Next]_vars /\ WF_vars(MarkOverdue)

-----------------------------------------------------------------------------
(* 不変条件                                                                *)

\* ローンのシェアパイの合計 = 未入金の行の元本の合計(EX-31 と UC-018 BR-008 から)
Inv_PieEqualsUnpaidPrincipal == Sum(loan) = SumPrin(Unpaid)

\* 完済済みのローンに、未入金の行は残らない(brief BR-22: 元本・利息の返済が完了)
Inv_CompletedMeansSettled == loanStatus = "COMPLETED" => Unpaid = {}

\* 未入金の行は、いつか記録できる(持分 0 で按分できない行が残らない)
Inv_EveryUnpaidRowIsPayable == Unpaid # {} => Sum(loan) > 0

(* 活性                                                                    *)

\* 返済日を過ぎた未入金の行があれば、いずれ遅延として把握される(FR-017)
Live_OverdueIsDetected == HasOverdue ~> (loanStatus = "OVERDUE" \/ ~HasOverdue)

=============================================================================
