-- docs/data-model.md のテーブルをそのまま作る。
-- 金額は NUMERIC(15,0)(円単位)。version は集約の根(deal, facility)の楽観的排他制御。
-- CHECK は NULL を通す(結果が UNKNOWN なら成り立つ扱い)ので、NULL になりうる列は
-- 「IS NULL / IS NOT NULL」を明示して、どの組み合わせでも TRUE か FALSE になるように書く。

-- ID はアプリが採番してから INSERT する(ドメインが新しい行の ID を知るため)。全テーブルで 1 つの順序を使う。
CREATE SEQUENCE entity_id_seq;

CREATE TABLE organization (
    id   BIGINT       PRIMARY KEY DEFAULT nextval('entity_id_seq'),
    name VARCHAR(200) NOT NULL UNIQUE,
    kind VARCHAR(30)  NOT NULL CHECK (kind IN ('FINANCIAL_INSTITUTION', 'BORROWER'))
);

-- Formation dealStatus
CREATE TABLE deal (
    id                       BIGINT        PRIMARY KEY,
    borrower_organization_id BIGINT        NOT NULL REFERENCES organization (id),
    lead_organization_id     BIGINT        NOT NULL REFERENCES organization (id),
    purpose                  VARCHAR(2000) NOT NULL,
    currency                 VARCHAR(3)    NOT NULL,
    status                   VARCHAR(20)   NOT NULL
        CHECK (status IN ('PREPARING', 'FORMING', 'FORMED', 'WITHDRAWN', 'DECLINED')),
    version                  INTEGER       NOT NULL
);

-- Formation partStatus, offer
CREATE TABLE deal_participant (
    deal_id           BIGINT        NOT NULL REFERENCES deal (id),
    organization_id   BIGINT        NOT NULL REFERENCES organization (id),
    role              VARCHAR(20)   NOT NULL CHECK (role IN ('LEAD_ARRANGER', 'INVESTOR')),
    status            VARCHAR(20)   NOT NULL CHECK (status IN ('INVITED', 'ACCEPTED', 'DECLINED')),
    commitment_amount NUMERIC(15,0),
    PRIMARY KEY (deal_id, organization_id),
    -- 応諾した出資者だけが応諾額(1 以上)を持つ。リード銀行は ACCEPTED でも NULL(spec の leadShare)
    CONSTRAINT deal_participant_commitment CHECK (
        CASE WHEN role = 'INVESTOR' AND status = 'ACCEPTED'
             THEN commitment_amount IS NOT NULL AND commitment_amount >= 1
             ELSE commitment_amount IS NULL
        END),
    CONSTRAINT deal_participant_lead_accepted CHECK (role <> 'LEAD_ARRANGER' OR status = 'ACCEPTED')
);

-- 融資案件ごとに LEAD_ARRANGER は 1 行まで
CREATE UNIQUE INDEX deal_participant_one_lead ON deal_participant (deal_id) WHERE role = 'LEAD_ARRANGER';

-- Formation facStatus。コミットメント額は facility_share の合計で、列に持たない
CREATE TABLE facility (
    id         BIGINT      PRIMARY KEY,
    deal_id    BIGINT      NOT NULL UNIQUE REFERENCES deal (id),
    start_date DATE        NOT NULL,
    end_date   DATE        NOT NULL,
    status     VARCHAR(10) NOT NULL CHECK (status IN ('DRAFT', 'FIXED')),
    version    INTEGER     NOT NULL,
    CONSTRAINT facility_period CHECK (end_date > start_date)
);

-- Formation share, leadShare / Drawdown FacShares
CREATE TABLE facility_share (
    facility_id     BIGINT        NOT NULL REFERENCES facility (id),
    organization_id BIGINT        NOT NULL REFERENCES organization (id),
    amount          NUMERIC(15,0) NOT NULL CHECK (amount >= 1),
    PRIMARY KEY (facility_id, organization_id)
);

-- Formation ringi
CREATE TABLE formation_approval (
    id           BIGINT      PRIMARY KEY,
    deal_id      BIGINT      NOT NULL REFERENCES deal (id),
    status       VARCHAR(20) NOT NULL
        CHECK (status IN ('IN_REVIEW', 'APPROVED', 'REJECTED', 'REMANDED', 'VOID')),
    submitted_at TIMESTAMP   NOT NULL,
    decided_at   TIMESTAMP,
    CONSTRAINT formation_approval_decided CHECK ((status = 'IN_REVIEW') = (decided_at IS NULL))
);

-- IN_REVIEW は融資案件ごとに 1 行まで
CREATE UNIQUE INDEX formation_approval_one_in_review ON formation_approval (deal_id) WHERE status = 'IN_REVIEW';

-- Repayment loanStatus。元本の残高は loan_share の合計で、列に持たない
CREATE TABLE loan (
    id          BIGINT      PRIMARY KEY,
    facility_id BIGINT      NOT NULL UNIQUE REFERENCES facility (id),
    status      VARCHAR(20) NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE', 'OVERDUE', 'COMPLETED'))
);

-- Drawdown・Repayment loan。amount <= facility_share.amount(Inv_LoanWithinFacility)はドメインで守る
CREATE TABLE loan_share (
    loan_id         BIGINT        NOT NULL REFERENCES loan (id),
    organization_id BIGINT        NOT NULL REFERENCES organization (id),
    amount          NUMERIC(15,0) NOT NULL CHECK (amount >= 0),
    PRIMARY KEY (loan_id, organization_id)
);

-- Drawdown ddStatus, ddAmount, ddExecDay
CREATE TABLE drawdown (
    id                   BIGINT        PRIMARY KEY,
    facility_id          BIGINT        NOT NULL REFERENCES facility (id),
    amount               NUMERIC(15,0) NOT NULL CHECK (amount >= 1),
    annual_interest_rate NUMERIC(9,6)  NOT NULL CHECK (annual_interest_rate BETWEEN 0 AND 100),
    drawdown_date        DATE          NOT NULL,
    term_months          INTEGER       NOT NULL CHECK (term_months BETWEEN 1 AND 600),
    repayment_method     VARCHAR(30)   NOT NULL CHECK (repayment_method IN ('EQUAL_INSTALLMENT', 'BULLET_PAYMENT')),
    status               VARCHAR(20)   NOT NULL CHECK (status IN ('REQUESTED', 'EXECUTED', 'CANCELLED')),
    executed_at          TIMESTAMP,
    CONSTRAINT drawdown_executed CHECK ((status = 'EXECUTED') = (executed_at IS NOT NULL))
);

-- REQUESTED はファシリティごとに 1 行まで(UC-016 BR-007)
CREATE UNIQUE INDEX drawdown_one_requested ON drawdown (facility_id) WHERE status = 'REQUESTED';

-- Drawdown req, rev, answer, contrib
CREATE TABLE drawdown_contribution (
    drawdown_id      BIGINT        NOT NULL REFERENCES drawdown (id),
    organization_id  BIGINT        NOT NULL REFERENCES organization (id),
    requested_amount NUMERIC(15,0) NOT NULL CHECK (requested_amount >= 0),
    request_revision INTEGER       NOT NULL CHECK (request_revision >= 1),
    answer           VARCHAR(20)   NOT NULL CHECK (answer IN ('PENDING', 'ACCEPTED', 'DECLINED', 'INCREASED')),
    answered_amount  NUMERIC(15,0),
    PRIMARY KEY (drawdown_id, organization_id),
    -- PENDING なら NULL、それ以外は NOT NULL で回答の種類と合う額(UC-017 BR-001)
    CONSTRAINT drawdown_contribution_answer CHECK (
        CASE answer
            WHEN 'PENDING'   THEN answered_amount IS NULL
            WHEN 'ACCEPTED'  THEN answered_amount IS NOT NULL AND answered_amount = requested_amount
            WHEN 'DECLINED'  THEN answered_amount IS NOT NULL AND answered_amount = 0
            WHEN 'INCREASED' THEN answered_amount IS NOT NULL AND answered_amount > requested_amount
            ELSE FALSE
        END)
);

-- Drawdown ringis
CREATE TABLE contribution_approval (
    id               BIGINT        PRIMARY KEY,
    drawdown_id      BIGINT        NOT NULL,
    organization_id  BIGINT        NOT NULL,
    request_revision INTEGER       NOT NULL CHECK (request_revision >= 1),
    answer           VARCHAR(20)   NOT NULL CHECK (answer IN ('ACCEPTED', 'DECLINED', 'INCREASED')),
    amount           NUMERIC(15,0) NOT NULL CHECK (amount >= 0),
    status           VARCHAR(20)   NOT NULL CHECK (status IN ('IN_REVIEW', 'APPROVED', 'REJECTED', 'REMANDED')),
    applied          BOOLEAN       NOT NULL,
    submitted_at     TIMESTAMP     NOT NULL,
    decided_at       TIMESTAMP,
    FOREIGN KEY (drawdown_id, organization_id) REFERENCES drawdown_contribution (drawdown_id, organization_id),
    CONSTRAINT contribution_approval_decided CHECK ((status = 'IN_REVIEW') = (decided_at IS NULL)),
    CONSTRAINT contribution_approval_declined CHECK (answer <> 'DECLINED' OR amount = 0),
    -- 回答を確定させるのは、承認と、否決(辞退で確定、FixRejectedAnswer)だけ
    CONSTRAINT contribution_approval_applied CHECK (NOT applied OR status IN ('APPROVED', 'REJECTED'))
);

-- 同じ依頼額の版への判断待ちの稟議は 1 つまで(差し戻しの後にだけ起案し直せる)
CREATE UNIQUE INDEX contribution_approval_one_in_review
    ON contribution_approval (drawdown_id, organization_id, request_revision) WHERE status = 'IN_REVIEW';

-- Repayment rows。元本の合計 = drawdown.amount(UC-018 BR-008)はドメインで守る
CREATE TABLE repayment_schedule_item (
    id             BIGINT        PRIMARY KEY,
    drawdown_id    BIGINT        NOT NULL REFERENCES drawdown (id),
    installment_no INTEGER       NOT NULL CHECK (installment_no BETWEEN 1 AND 600),
    due_date       DATE          NOT NULL,
    principal      NUMERIC(15,0) NOT NULL CHECK (principal >= 0),
    interest       NUMERIC(15,0) NOT NULL CHECK (interest >= 0),
    UNIQUE (drawdown_id, installment_no)
);

-- 行が入金済み ⇔ repayment がある。入金の額は行の principal・interest そのもの
CREATE TABLE repayment (
    id               BIGINT    PRIMARY KEY,
    schedule_item_id BIGINT    NOT NULL UNIQUE REFERENCES repayment_schedule_item (id),
    received_on      DATE      NOT NULL,
    recorded_at      TIMESTAMP NOT NULL
);

CREATE TABLE repayment_distribution (
    repayment_id    BIGINT        NOT NULL REFERENCES repayment (id),
    organization_id BIGINT        NOT NULL REFERENCES organization (id),
    principal       NUMERIC(15,0) NOT NULL CHECK (principal >= 0),
    interest        NUMERIC(15,0) NOT NULL CHECK (interest >= 0),
    PRIMARY KEY (repayment_id, organization_id)
);
