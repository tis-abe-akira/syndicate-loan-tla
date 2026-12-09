package com.example.syndicateloan;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.syndicateloan.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/**
 * V1 の CHECK と部分ユニーク索引が、docs/data-model.md のとおりに不正な行を拒むこと。
 * 特に、NULL になりうる列の CHECK が NULL を素通りさせないこと。各テストはロールバックする。
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class SchemaConstraintTest {

    @Autowired
    JdbcClient jdbc;

    long borrower;
    long lead;
    long investor;
    long deal;
    long facility;
    long drawdown;

    @BeforeEach
    void baseRows() {
        borrower = org("借り手", "BORROWER");
        lead = org("リード", "FINANCIAL_INSTITUTION");
        investor = org("出資者", "FINANCIAL_INSTITUTION");
        deal = nextId();
        jdbc.sql("INSERT INTO deal VALUES (?, ?, ?, '運転資金', 'JPY', 'FORMED', 0)")
                .params(deal, borrower, lead)
                .update();
        facility = nextId();
        jdbc.sql("INSERT INTO facility VALUES (?, ?, DATE '2027-01-01', DATE '2027-12-31', 'FIXED', 0)")
                .params(facility, deal)
                .update();
        drawdown = insertDrawdown("REQUESTED", "NULL");
    }

    @Test
    void contribution_answered_amount_is_null_exactly_when_pending() {
        assertThatCode(() -> contribution(lead, "PENDING", null)).doesNotThrowAnyException();
        assertThatCode(() -> contribution(investor, "DECLINED", 0L)).doesNotThrowAnyException();
    }

    @Test
    void contribution_rejects_an_answer_without_amount() {
        assertThatThrownBy(() -> contribution(lead, "ACCEPTED", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void contribution_rejects_an_amount_while_pending() {
        assertThatThrownBy(() -> contribution(lead, "PENDING", 5L)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void contribution_rejects_an_increase_that_is_not_larger() {
        assertThatThrownBy(() -> contribution(lead, "INCREASED", 5L))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void accepted_investor_must_have_a_commitment() {
        assertThatThrownBy(() -> participant(investor, "INVESTOR", "ACCEPTED", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void lead_has_no_commitment() {
        assertThatCode(() -> participant(lead, "LEAD_ARRANGER", "ACCEPTED", null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> participant(investor, "LEAD_ARRANGER", "ACCEPTED", 10L))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void one_formation_approval_in_review_per_deal() {
        approval("IN_REVIEW");
        assertThatThrownBy(() -> approval("IN_REVIEW")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void decided_formation_approval_has_decided_at() {
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO formation_approval VALUES (?, ?, 'APPROVED', now(), NULL)")
                        .params(nextId(), deal)
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void one_requested_drawdown_per_facility() {
        assertThatThrownBy(() -> insertDrawdown("REQUESTED", "NULL"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void executed_drawdown_has_executed_at() {
        assertThatThrownBy(() -> insertDrawdown("EXECUTED", "NULL"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private long org(String name, String kind) {
        long id = nextId();
        jdbc.sql("INSERT INTO organization VALUES (?, ?, ?)")
                .params(id, name + id, kind)
                .update();
        return id;
    }

    private long insertDrawdown(String status, String executedAt) {
        long id = nextId();
        jdbc.sql("INSERT INTO drawdown VALUES (?, ?, 10, 1.5, DATE '2027-01-10', 3, 'BULLET_PAYMENT', ?, "
                        + executedAt + ")")
                .params(id, facility, status)
                .update();
        return id;
    }

    private void contribution(long organization, String answer, Long answeredAmount) {
        jdbc.sql("INSERT INTO drawdown_contribution VALUES (?, ?, 5, 1, ?, ?)")
                .params(drawdown, organization, answer, answeredAmount)
                .update();
    }

    private void participant(long organization, String role, String status, Long commitment) {
        jdbc.sql("INSERT INTO deal_participant VALUES (?, ?, ?, ?, ?)")
                .params(deal, organization, role, status, commitment)
                .update();
    }

    private void approval(String status) {
        jdbc.sql("INSERT INTO formation_approval VALUES (?, ?, ?, now(), NULL)")
                .params(nextId(), deal, status)
                .update();
    }

    private long nextId() {
        return jdbc.sql("SELECT nextval('entity_id_seq')").query(Long.class).single();
    }
}
