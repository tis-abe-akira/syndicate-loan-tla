# データモデル

`spec/*.tla` の**修正版**(`*_Fixed.cfg`、`Fix* = TRUE`)を正とし、TLA+ が抽象化して捨てた属性・型・桁だけを [ddd-syndicate-loan の entity_model.md](https://github.com/tis-abe-akira/ddd-syndicate-loan/blob/main/docs/entity_model.md) から借りる。

## 決め方

| 決めること | 出どころ |
|---|---|
| エンティティ、キー、多重度、状態の値、遷移の条件、不変条件 | `spec/*.tla`(修正版) |
| 金額・日付・利率などの型と桁、利息・返済日の計算 | entity_model.md、UC-016〜019 |
| spec が持たないもの(組織、稟議の履歴、入金の記録) | 下の「spec から足したもの」 |

spec の検査用の変数はテーブルにしない。`confRev`(検査用)、`respecified`・`MaxDrawdowns`・`MaxRespecify`(状態空間を有限にするため)、`today`(アプリでは時計)。

## spec から足したもの

| spec の穴 | このモデルでの決め方 |
|---|---|
| 当事者が Formation(`Investors` + `leadShare`)と Drawdown・Repayment(`Lenders`)でつながらない | `organization` に一本化する。参加金融機関 = 出資者 ∪ {リード銀行} |
| ドローダウン・稟議を上書きしている | 行を残す。ドローダウン・拠出・稟議はすべて履歴の行 |
| 入金は `paid` フラグだけで、按分の結果を残さない | `repayment`(入金)と `repayment_distribution`(按分)を持つ。行が入金済み ⇔ `repayment` がある |
| 取下げ・謝絶で `facStatus' = "NONE"` | ファシリティと持分の行を消す(`Inv_TerminatedDealIsClean`)。経緯は `deal.status` と稟議の行に残る |
| 稟議の中身(経路・合議) | 持たない。結果(承認・否決・差し戻し)だけを受ける |

entity_model.md から外したもの: 申込・審査・開示・手数料・振替依頼・監査・利用者・稟議の経路。spec が扱わない領域だから。

## ER 図

```mermaid
erDiagram
    ORGANIZATION ||--o{ DEAL : "borrows in / leads"
    DEAL ||--o{ DEAL_PARTICIPANT : "has"
    ORGANIZATION ||--o{ DEAL_PARTICIPANT : "takes part as"
    DEAL ||--o| FACILITY : "is formed into"
    DEAL ||--o{ FORMATION_APPROVAL : "is approved by"
    FACILITY ||--|{ FACILITY_SHARE : "has"
    FACILITY ||--o| LOAN : "is drawn into"
    LOAN ||--|{ LOAN_SHARE : "has"
    FACILITY ||--o{ DRAWDOWN : "is drawn by"
    DRAWDOWN ||--|{ DRAWDOWN_CONTRIBUTION : "is funded by"
    DRAWDOWN_CONTRIBUTION ||--o{ CONTRIBUTION_APPROVAL : "is answered through"
    DRAWDOWN ||--o{ REPAYMENT_SCHEDULE_ITEM : "is repaid by"
    REPAYMENT_SCHEDULE_ITEM ||--o| REPAYMENT : "is settled by"
    REPAYMENT ||--|{ REPAYMENT_DISTRIBUTION : "is distributed as"
```

## テーブル

金額は `NUMERIC(15,0)`(円単位)。`version` は楽観的排他制御。

### organization

| 列 | 型 | 制約 |
|---|---|---|
| id | BIGINT | PK |
| name | VARCHAR(200) | NOT NULL, UNIQUE |
| kind | VARCHAR(30) | `FINANCIAL_INSTITUTION`, `BORROWER` |

### deal (Formation `dealStatus`)

| 列 | 型 | 制約 |
|---|---|---|
| id | BIGINT | PK |
| borrower_organization_id | BIGINT | FK organization |
| lead_organization_id | BIGINT | FK organization |
| purpose | VARCHAR(2000) | NOT NULL |
| currency | VARCHAR(3) | NOT NULL |
| status | VARCHAR(20) | `PREPARING`, `FORMING`, `FORMED`, `WITHDRAWN`, `DECLINED` |
| version | INTEGER | NOT NULL |

申込・審査(`APPLIED`, `SCREENING`)は spec の外なので、`PREPARING` から始める。

### deal_participant (Formation `partStatus`, `offer`)

| 列 | 型 | 制約 |
|---|---|---|
| deal_id, organization_id | BIGINT | PK, FK |
| role | VARCHAR(20) | `LEAD_ARRANGER`, `INVESTOR` |
| status | VARCHAR(20) | `INVITED`, `ACCEPTED`, `DECLINED` |
| commitment_amount | NUMERIC(15,0) | `INVESTOR` で `ACCEPTED` なら 1 以上、それ以外(リード銀行を含む)は NULL |

- 融資案件ごとに `LEAD_ARRANGER` はちょうど 1 行で、`deal.lead_organization_id` と同じ。状態は `ACCEPTED`、`commitment_amount` は NULL(リード銀行の持分は応諾額で裏付けない。spec の `leadShare`)。
- 回答を変えられるのは `deal.status = PREPARING` のときだけ(`FixParticipationLock`)。

### facility (Formation `facStatus`)

| 列 | 型 | 制約 |
|---|---|---|
| id | BIGINT | PK |
| deal_id | BIGINT | FK deal, UNIQUE |
| start_date, end_date | DATE | `end_date > start_date` |
| status | VARCHAR(10) | `DRAFT`, `FIXED` |
| version | INTEGER | ドローダウン・返済の操作の排他にも使う |

コミットメント額は `facility_share` の合計で、列に持たない(spec の `Commitment`)。

### facility_share (Formation `share`, `leadShare` / Drawdown `FacShares`)

| 列 | 型 | 制約 |
|---|---|---|
| facility_id, organization_id | BIGINT | PK, FK |
| amount | NUMERIC(15,0) | 1 以上 |

- 出資者の行は `ACCEPTED` で、`amount <= commitment_amount`(`SharesBacked`)。
- `FIXED` の後は変えない(`Prop_FixedIsFrozen`)。

### formation_approval (Formation `ringi`)

| 列 | 型 | 制約 |
|---|---|---|
| id | BIGINT | PK |
| deal_id | BIGINT | FK deal |
| status | VARCHAR(20) | `IN_REVIEW`, `APPROVED`, `REJECTED`, `REMANDED`, `VOID` |
| submitted_at, decided_at | TIMESTAMP | `IN_REVIEW` なら decided_at は NULL |

- `IN_REVIEW` は融資案件ごとに 1 行まで(部分ユニーク索引)。
- 謝絶で `IN_REVIEW` は `VOID`。承認が来ても融資案件が `FORMING` でなければ `VOID`(`FixApprovalGuard`)。

### loan (Repayment `loanStatus`)

| 列 | 型 | 制約 |
|---|---|---|
| id | BIGINT | PK |
| facility_id | BIGINT | FK facility, UNIQUE |
| status | VARCHAR(20) | `DRAFT`, `ACTIVE`, `OVERDUE`, `COMPLETED` |

初回の実行で `DRAFT`、初回の入金で `ACTIVE`。`DRAFT` からも `OVERDUE` になれる(`FixOverdue`)。元本の残高は `loan_share` の合計で、列に持たない。

### loan_share (Drawdown・Repayment `loan`)

| 列 | 型 | 制約 |
|---|---|---|
| loan_id, organization_id | BIGINT | PK, FK |
| amount | NUMERIC(15,0) | 0 以上 |

`amount <= facility_share.amount`(`Inv_LoanWithinFacility`)。

### drawdown (Drawdown `ddStatus`, `ddAmount`, `ddExecDay`)

| 列 | 型 | 制約 |
|---|---|---|
| id | BIGINT | PK |
| facility_id | BIGINT | FK facility |
| amount | NUMERIC(15,0) | 1 以上 |
| annual_interest_rate | NUMERIC(9,6) | 0〜100 |
| drawdown_date | DATE | NOT NULL |
| term_months | INTEGER | 1〜600 |
| repayment_method | VARCHAR(30) | `EQUAL_INSTALLMENT`, `BULLET_PAYMENT` |
| status | VARCHAR(20) | `REQUESTED`, `EXECUTED`, `CANCELLED` |
| executed_at | TIMESTAMP | `EXECUTED` なら NOT NULL |

`REQUESTED` はファシリティごとに 1 行まで(部分ユニーク索引)。

### drawdown_contribution (Drawdown `req`, `rev`, `answer`, `contrib`)

| 列 | 型 | 制約 |
|---|---|---|
| drawdown_id, organization_id | BIGINT | PK, FK |
| requested_amount | NUMERIC(15,0) | 0 以上 |
| request_revision | INTEGER | 1 以上 |
| answer | VARCHAR(20) | `PENDING`, `ACCEPTED`, `DECLINED`, `INCREASED` |
| answered_amount | NUMERIC(15,0) | `PENDING` なら NULL、それ以外は NOT NULL |

- `ACCEPTED` は `answered_amount = requested_amount`、`DECLINED` は 0、`INCREASED` は `> requested_amount`。
- 依頼したときは `requested_amount` の合計 = `drawdown.amount`。指定し直した後は「変えない行の確定額 + 変えた行の依頼額 = `drawdown.amount`」(`FixRespecify`)。だから依頼額の合計 = 引き出す額は、いつも成り立つ制約ではない。

### contribution_approval (Drawdown `ringis`)

| 列 | 型 | 制約 |
|---|---|---|
| id | BIGINT | PK |
| drawdown_id, organization_id | BIGINT | FK drawdown_contribution |
| request_revision | INTEGER | 起案した依頼額の版 |
| answer | VARCHAR(20) | `ACCEPTED`, `DECLINED`, `INCREASED` |
| amount | NUMERIC(15,0) | 0 以上 |
| status | VARCHAR(20) | `IN_REVIEW`, `APPROVED`, `REJECTED`, `REMANDED` |
| applied | BOOLEAN | 決裁で拠出の回答を確定させたか(承認、または否決による辞退の確定) |
| submitted_at, decided_at | TIMESTAMP | |

- 承認で回答を確定させるのは、ドローダウンが `REQUESTED`、版が今の版、回答が `PENDING` のときだけ。それ以外の承認は `applied = false`。
- 否決は、今の版で回答が `PENDING` なら辞退(0)で確定する(`FixRejectedAnswer`)。差し戻しの後は、同じ版で起案し直せる。

### repayment_schedule_item (Repayment `rows`)

| 列 | 型 | 制約 |
|---|---|---|
| id | BIGINT | PK |
| drawdown_id | BIGINT | FK drawdown |
| installment_no | INTEGER | 1〜600, UNIQUE(drawdown_id, installment_no) |
| due_date | DATE | NOT NULL |
| principal, interest | NUMERIC(15,0) | 0 以上 |

元本の合計 = `drawdown.amount`(UC-018 BR-008)。

### repayment

| 列 | 型 | 制約 |
|---|---|---|
| id | BIGINT | PK |
| schedule_item_id | BIGINT | FK, UNIQUE |
| received_on | DATE | NOT NULL |
| recorded_at | TIMESTAMP | NOT NULL |

- 入金の額は行の `principal`・`interest` そのもので、列に持たない。
- 同じドローダウンの古い行から順に記録する(`FixPayInOrder`)。

### repayment_distribution

| 列 | 型 | 制約 |
|---|---|---|
| repayment_id, organization_id | BIGINT | PK, FK |
| principal, interest | NUMERIC(15,0) | 0 以上 |

入金の時点の `loan_share` で按分する(最大剰余方式、UC-016 BR-005)。合計は行の額に 1 円の差もなく等しい。

## 不変条件の守り方

| spec | 守る場所 |
|---|---|
| 状態の値、回答と金額の組、`REQUESTED` は 1 つ、`IN_REVIEW` は 1 つ | DB の CHECK・部分ユニーク索引 |
| `Inv_FixedOnlyWhenFormed`, `Inv_FixedSharesBacked`, `Inv_TerminatedDealIsClean` | ドメイン(融資案件の集約) |
| `Inv_LoanWithinFacility`, `Inv_ConfirmedIsCurrentRevision`, `Inv_AnsweredDrawdownCanProceed`, `Inv_PendingCanBeAnswered` | ドメイン(ファシリティの集約) |
| `Inv_PieEqualsUnpaidPrincipal`, `Inv_CompletedMeansSettled`, `Inv_EveryUnpaidRowIsPayable` | ドメイン(ファシリティの集約) |
| 操作どうしの直列化(BR-30) | 集約の根(`deal`, `facility`)の `version` |
