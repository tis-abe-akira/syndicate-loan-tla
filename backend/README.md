# バックエンド

`spec/*.tla` の修正版(`Fix*` = TRUE)を、[docs/data-model.md](../docs/data-model.md) のデータモデルの上に Spring Boot で書いたものです。[画面](../frontend/README.md)から使う API を `/api` に出します。

## 動かす

Java は mise が入れます(`temurin-25`)。テストと開発用の起動には Docker が要ります(Testcontainers の PostgreSQL)。

| コマンド | 内容 |
|---|---|
| `mise run test:backend` | `./mvnw verify`。単体・性質・API・ArchUnit のテスト一式 |
| `mise run pit:backend` | 集約(`domain`)のミューテーションテスト。レポートは `target/pit-reports/index.html` |
| `mise run dev:backend` | 開発用に起動する。PostgreSQL は Testcontainers、サンプルの組織(4 社)入り。`http://localhost:18080/api` |

手元の PostgreSQL で起動するときは `./mvnw spring-boot:run`。接続先は `DATABASE_URL`・`DATABASE_USERNAME`・`DATABASE_PASSWORD`(既定は `localhost:55432/syndicate_loan`)、ポートは `SERVER_PORT`(既定 18080)で変えます。

API の一覧と型は OpenAPI(`/v3/api-docs`)で見られます。

## 構成

```
com.example.syndicateloan
├── organization   組織(借り手・金融機関)
├── deal           融資案件の集約(Formation.tla)。根は deal、排他は deal.version
├── lending        ファシリティの貸出の集約(Drawdown.tla・Repayment.tla)。根は facility、排他は facility.version
└── shared         金額の Share Pie と按分、エラーコード、時計など
```

それぞれ `domain`(集約。Spring も JDBC も使わない純粋な Java)、`application`(読む → 操作 → 書く、トランザクションの境界)、`persistence`(JdbcClient)、`web`(コントローラ)に分けます。

- 操作は、新しい集約か、型の付いたエラー(`ErrorCode`)を返します。状態の enum が、許す遷移を持ちます。
- 書くときは `UPDATE ... WHERE version = ?` で、読んだ後に別の操作が書いていれば 409 で拒みます。
- 「今日」は注入した `Clock`(日本時間)から取ります。テストと dev プロファイルは、動かせる時計(`MutableClock`)に替えます。
- 遅延の判定(MarkOverdue)は、日次の処理(`syndicate-loan.overdue-check-cron`、既定は日本時間 0:05)と API の両方から動かします。

## API

| 操作 | メソッドとパス |
|---|---|
| 組織の登録・一覧 | `POST` / `GET /api/organizations` |
| 融資案件の作成・一覧・取得 | `POST` / `GET /api/deals`、`GET /api/deals/{dealId}` |
| 出資者を招く | `POST /api/deals/{dealId}/participants` |
| 参加の回答 | `PUT /api/deals/{dealId}/participants/{organizationId}/answer` |
| ファシリティの組成・修正 | `PUT /api/deals/{dealId}/facility` |
| 組成の稟議の起案・決裁 | `POST /api/deals/{dealId}/formation-approvals`、`POST .../formation-approvals/{approvalId}/decision` |
| 取下げ・謝絶 | `POST /api/deals/{dealId}/withdrawal`、`POST /api/deals/{dealId}/declination` |
| FIXED のファシリティの一覧・取得 | `GET /api/facilities`、`GET /api/facilities/{facilityId}` |
| ドローダウンの依頼 | `POST /api/facilities/{facilityId}/drawdowns` |
| 拠出の回答の稟議の起案 | `POST .../drawdowns/{drawdownId}/contributions/{organizationId}/approvals` |
| 回答の稟議の決裁 | `POST /api/facilities/{facilityId}/contribution-approvals/{approvalId}/decision` |
| 依頼額の指定し直し | `PUT .../drawdowns/{drawdownId}/requested-amounts` |
| 実行・取消 | `POST .../drawdowns/{drawdownId}/execution`、`POST .../drawdowns/{drawdownId}/cancellation` |
| 入金の記録 | `POST /api/facilities/{facilityId}/schedule-items/{scheduleItemId}/repayment` |
| 遅延の判定 | `POST /api/facilities/{facilityId}/overdue-check` |
| 「今日」の取得・変更(dev プロファイルだけ) | `GET` / `PUT /api/dev/clock` |

操作の応答は、操作の後の集約の全体です。画面がそのまま描けるよう、組織名と導いた値を添えます(コミットメント額、利用可能額、元本の残高、確定した拠出額の合計、起案できるか、延滞か、入金の配分)。

拒んだ操作は RFC 9457 の Problem Details で返します。`code` が分岐に使うエラーコード、`detail` が人の読む説明です。

| 状態 | 意味 |
|---|---|
| 400 | 要求の形が正しくない(`VALIDATION_FAILED`、`MALFORMED_REQUEST`) |
| 404 | 対象がない(`DEAL_NOT_FOUND` など) |
| 409 | 今の状態ではできない(`PARTICIPATION_LOCKED`、`EARLIER_ROW_UNPAID`、`CONCURRENT_UPDATE` など) |
| 422 | 業務ルールに合わない(`SHARES_NOT_BACKED`、`RESPECIFIED_TOTAL_MISMATCH` など) |

## テストと仕様の対応

| テスト | 確かめること |
|---|---|
| `FormationPropertyTest` | `Formation_Fixed.cfg` の不変条件と性質を、ランダムな操作の列で 1 手ごとに |
| `LendingPropertyTest` | `Drawdown_Fixed.cfg`・`Repayment_Fixed.cfg` の不変条件と、`Live_OverdueIsDetected` を 1 手ごとに |
| `DealRulesTest`・`FacilityLendingRulesTest` | 各操作のガードを、拒む理由のエラーコードと境界の値まで(画面に返す「なぜできないか」)。遅延から返済中への戻り方 |
| `SharePieProrationTest` | UC-016 BR-005 の按分(EX-01〜EX-06 と、合計・余りの性質) |
| `RepaymentScheduleTest` | UC-018 BR-005〜007 の返済予定表(有理数で解いた数値例と、元本の合計 = 引き出す額) |
| `TlcCounterexampleApiTest` | README 第 4 節の F-1〜F-6 の反例の手順を HTTP で送り、修正版どおりに振る舞うこと |
| `HappyPathApiTest` | 組成 → ドローダウン → 実行 → すべての返済 → 完済 |
| `SchemaConstraintTest` | V1 の CHECK と部分ユニーク索引が、不正な行を拒むこと |
| `OpenApiContractTest` | 応答で null になりうる項目が、OpenAPI でも null を許すこと(画面の型を OpenAPI から作るため) |
| `ProblemDetailsApiTest` | 形の正しくない要求(400)も `code` を持つ Problem Details で拒むこと |
| `OptimisticLockTest` | 同じ版を読んだ 2 つの操作のうち、後の方が `CONCURRENT_UPDATE` で拒まれること |
| `ArchitectureTest` | `domain` が Spring・JDBC に依存しない。`web` が DB に触れない |
| `DevClockApiTest`・`DevClockNotExposedTest` | dev プロファイルだけが「今日」を動かす API を出し、業務の時計がそれに従うこと |

## 仕様から決めたこと

- **按分の同点**: 余りの大きい順のあと、持分の大きい順、組織 ID の小さい順(登録の早い順)に 1 円ずつ配ります。
- **返済予定表**: 月利は年利 ÷ 12 の有理数のまま計算し、毎回の支払額は切り上げ、利息は切り捨てます。最後の回が元本を必ず 1 円以上含むように、それより前の回の元本は「残高 − 1」で止めます(F-5 の修正が「最後の行は元本を含む」に頼るため)。元利均等返済では、引き出す額を返済回数以上にします。
- **営業日の調整はしません**: 返済日は実行日と同じ日(月末にない日なら月末)で、休日の繰り延べは扱いません。
- **遅延の判定は冪等**: 遅延にするものがなければ何も書きません。日次の処理から何度動かしても同じです。
- **画面の版(If-Match)はまだ受けません**: 排他は「読んでから書くまで」のあいだだけです。拠出の回答だけは、見ていた依頼額の版(`requestRevision`)を送り、違えば拒みます(UC-017 BR-005)。
- **日時は TIMESTAMP(時差なし)**で、日本時間の壁時計の時刻を持ちます。
- **開発用の時計**: dev プロファイル(`dev:backend`)では、「今日」を `PUT /api/dev/clock {"today": "2027-01-15"}` で動かせます。起動したときは実際の今日(日本時間)で、時刻はその日の 9:00 に止まります。実行日や返済日を画面から迎えるためのものです。他のプロファイルでは、この API はありません(404)。
