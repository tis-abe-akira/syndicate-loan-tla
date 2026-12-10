package com.example.syndicateloan.deal.domain;

import static com.example.syndicateloan.shared.domain.ErrorCode.ALREADY_PARTICIPATING;
import static com.example.syndicateloan.shared.domain.ErrorCode.APPROVAL_NOT_FOUND;
import static com.example.syndicateloan.shared.domain.ErrorCode.APPROVAL_NOT_IN_REVIEW;
import static com.example.syndicateloan.shared.domain.ErrorCode.FORMATION_APPROVAL_VOIDED;
import static com.example.syndicateloan.shared.domain.ErrorCode.DEAL_NOT_PREPARING;
import static com.example.syndicateloan.shared.domain.ErrorCode.EMPTY_COMMITMENT;
import static com.example.syndicateloan.shared.domain.ErrorCode.FACILITY_NOT_DRAFTED;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_COMMITMENT;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_DEAL;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_FACILITY_PERIOD;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_TRANSITION;
import static com.example.syndicateloan.shared.domain.ErrorCode.NO_ACCEPTED_INVESTOR;
import static com.example.syndicateloan.shared.domain.ErrorCode.PARTICIPATION_LOCKED;
import static com.example.syndicateloan.shared.domain.ErrorCode.PARTICIPANT_NOT_FOUND;
import static com.example.syndicateloan.shared.domain.ErrorCode.SHARES_NOT_BACKED;
import static com.example.syndicateloan.shared.domain.ErrorCode.SHARE_HOLDER_NOT_PARTICIPANT;
import static com.example.syndicateloan.support.Rejection.assertRejected;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.shared.domain.ApprovalDecision;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.SharePie;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/**
 * 融資案件の各操作のガード(UC-015、FR-020・040・041)を、拒む理由のエラーコードまで確かめる。不変条件は
 * {@link FormationPropertyTest} が確かめる。こちらは、画面に返す「なぜできないか」が正しいことを確かめる。
 */
class DealRulesTest {

    static final OrganizationId BORROWER = new OrganizationId(1);
    static final OrganizationId LEAD = new OrganizationId(2);
    static final OrganizationId A = new OrganizationId(3);
    static final OrganizationId OUTSIDER = new OrganizationId(9);
    static final LocalDate START = LocalDate.of(2027, 1, 1);
    static final LocalDate END = LocalDate.of(2027, 12, 31);
    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 9, 0);

    final AtomicLong counter = new AtomicLong(100);
    final IdGenerator ids = counter::incrementAndGet;

    @Test
    void create_puts_the_lead_in_as_an_accepted_participant() {
        Deal deal = Deal.create(ids, BORROWER, LEAD, "運転資金", "JPY").orElseThrow();
        assertThat(deal.status()).isEqualTo(DealStatus.PREPARING);
        assertThat(deal.participants().get(LEAD).role()).isEqualTo(ParticipantRole.LEAD_ARRANGER);
        assertRejected(Deal.create(ids, LEAD, LEAD, "運転資金", "JPY"), INVALID_DEAL);
    }

    @Test
    void invite_only_new_organizations_while_preparing() {
        Deal deal = invited();
        assertRejected(deal.invite(A), ALREADY_PARTICIPATING);
        assertRejected(submitted(drafted()).invite(OUTSIDER), DEAL_NOT_PREPARING);
    }

    @Test
    void answer_needs_an_investor_and_a_matching_commitment() {
        Deal deal = invited();
        assertRejected(deal.answerParticipation(OUTSIDER, ParticipationStatus.ACCEPTED, 1), PARTICIPANT_NOT_FOUND);
        assertRejected(deal.answerParticipation(LEAD, ParticipationStatus.ACCEPTED, 1), PARTICIPANT_NOT_FOUND);
        assertRejected(deal.answerParticipation(A, ParticipationStatus.ACCEPTED, 0), INVALID_COMMITMENT);
        assertRejected(deal.answerParticipation(A, ParticipationStatus.DECLINED, 1), INVALID_COMMITMENT);
        assertRejected(deal.answerParticipation(A, ParticipationStatus.INVITED, 0), INVALID_COMMITMENT);

        Deal accepted = deal.answerParticipation(A, ParticipationStatus.ACCEPTED, 1).orElseThrow();
        assertThat(accepted.participants().get(A).commitmentAmount()).isEqualTo(1);
        Deal declined = accepted.answerParticipation(A, ParticipationStatus.DECLINED, 0).orElseThrow();
        assertThat(declined.participants().get(A).status()).isEqualTo(ParticipationStatus.DECLINED);
    }

    @Test
    void form_checks_period_holders_acceptance_backing_and_total() {
        Deal invited = invited();
        Deal accepted = invited.answerParticipation(A, ParticipationStatus.ACCEPTED, 100).orElseThrow();

        assertRejected(accepted.formOrEdit(ids, START, START, pie(A, 100)), INVALID_FACILITY_PERIOD);
        assertRejected(accepted.formOrEdit(ids, START, END, pie(OUTSIDER, 1)), SHARE_HOLDER_NOT_PARTICIPANT);
        // リード銀行は応諾済みの参加者だが、出資者の応諾がなければ組成できない(UC-015 A1)
        assertRejected(invited.formOrEdit(ids, START, END, pie(LEAD, 100)), NO_ACCEPTED_INVESTOR);
        assertRejected(accepted.formOrEdit(ids, START, END, pie(A, 101)), SHARES_NOT_BACKED);
        assertRejected(accepted.formOrEdit(ids, START, END, pie(A, 0)), EMPTY_COMMITMENT);

        // リード銀行の持分は応諾額に縛られない。0 の持分は持たない
        Deal formed = accepted.formOrEdit(ids, START, END, SharePie.of(Map.of(A, 100L, LEAD, 500L, OUTSIDER, 0L)))
                .orElseThrow();
        assertThat(formed.facility().orElseThrow().shares().amounts()).isEqualTo(Map.of(A, 100L, LEAD, 500L));
        Deal edited = formed.formOrEdit(ids, START, END, pie(A, 50)).orElseThrow();
        assertThat(edited.facility().orElseThrow().id()).isEqualTo(formed.facility().orElseThrow().id());
        assertRejected(submitted(formed).formOrEdit(ids, START, END, pie(A, 50)), DEAL_NOT_PREPARING);
    }

    @Test
    void submit_needs_a_drafted_facility_while_preparing() {
        Deal accepted = invited().answerParticipation(A, ParticipationStatus.ACCEPTED, 100).orElseThrow();
        assertRejected(accepted.submitForApproval(ids, NOW), FACILITY_NOT_DRAFTED);

        Deal forming = submitted(drafted());
        assertThat(forming.status()).isEqualTo(DealStatus.FORMING);
        assertThat(forming.approvals()).singleElement().extracting(FormationApproval::status)
                .isEqualTo(FormationApprovalStatus.IN_REVIEW);
        assertRejected(forming.submitForApproval(ids, NOW), INVALID_TRANSITION);
        // F-1: 起案の後は回答を変えられない。起案の前に応諾額が下がっていれば、起案で拒む
        assertRejected(forming.answerParticipation(A, ParticipationStatus.DECLINED, 0), PARTICIPATION_LOCKED);
        Deal lowered = drafted().answerParticipation(A, ParticipationStatus.ACCEPTED, 99).orElseThrow();
        assertRejected(lowered.submitForApproval(ids, NOW), SHARES_NOT_BACKED);
    }

    @Test
    void approval_fixes_the_facility_and_is_decided_once() {
        Deal forming = submitted(drafted());
        long approval = forming.approvals().getFirst().id();
        assertRejected(forming.decideApproval(approval + 1000, ApprovalDecision.APPROVE, NOW), APPROVAL_NOT_FOUND);

        Deal formed = forming.decideApproval(approval, ApprovalDecision.APPROVE, NOW).orElseThrow();
        assertThat(formed.status()).isEqualTo(DealStatus.FORMED);
        assertThat(formed.facility().orElseThrow().status()).isEqualTo(FacilityStatus.FIXED);
        assertThat(formed.approvals().getFirst().status()).isEqualTo(FormationApprovalStatus.APPROVED);
        assertThat(formed.approvals().getFirst().decidedAt()).isEqualTo(NOW);
        assertRejected(formed.decideApproval(approval, ApprovalDecision.REJECT, NOW), APPROVAL_NOT_IN_REVIEW);
    }

    @Test
    void reject_and_remand_return_the_deal_to_preparing() {
        Deal forming = submitted(drafted());
        long approval = forming.approvals().getFirst().id();

        Deal rejected = forming.decideApproval(approval, ApprovalDecision.REJECT, NOW).orElseThrow();
        assertThat(rejected.status()).isEqualTo(DealStatus.PREPARING);
        assertThat(rejected.approvals().getFirst().status()).isEqualTo(FormationApprovalStatus.REJECTED);
        assertThat(rejected.facility().orElseThrow().status()).isEqualTo(FacilityStatus.DRAFT);

        Deal remanded = forming.decideApproval(approval, ApprovalDecision.REMAND, NOW).orElseThrow();
        assertThat(remanded.status()).isEqualTo(DealStatus.PREPARING);
        assertThat(remanded.approvals().getFirst().status()).isEqualTo(FormationApprovalStatus.REMANDED);
    }

    @Test
    void withdraw_only_while_preparing_and_drops_the_facility() {
        Deal withdrawn = drafted().withdraw().orElseThrow();
        assertThat(withdrawn.status()).isEqualTo(DealStatus.WITHDRAWN);
        assertThat(withdrawn.facility()).isEmpty();
        assertRejected(submitted(drafted()).withdraw(), INVALID_TRANSITION);
    }

    @Test
    void decline_voids_the_pending_approval_and_not_after_formed() {
        Deal forming = submitted(drafted());
        Deal declined = forming.decline(NOW).orElseThrow();
        assertThat(declined.status()).isEqualTo(DealStatus.DECLINED);
        assertThat(declined.facility()).isEmpty();
        assertThat(declined.approvals().getFirst().status()).isEqualTo(FormationApprovalStatus.VOID);
        assertRejected(
                declined.decideApproval(declined.approvals().getFirst().id(), ApprovalDecision.APPROVE, NOW),
                FORMATION_APPROVAL_VOIDED);

        Deal formed = forming.decideApproval(forming.approvals().getFirst().id(), ApprovalDecision.APPROVE, NOW)
                .orElseThrow();
        assertRejected(formed.decline(NOW), INVALID_TRANSITION);
    }

    private Deal invited() {
        return Deal.create(ids, BORROWER, LEAD, "運転資金", "JPY").orElseThrow().invite(A).orElseThrow();
    }

    private Deal drafted() {
        return invited()
                .answerParticipation(A, ParticipationStatus.ACCEPTED, 100)
                .orElseThrow()
                .formOrEdit(ids, START, END, pie(A, 100))
                .orElseThrow();
    }

    private Deal submitted(Deal deal) {
        return deal.submitForApproval(ids, NOW).orElseThrow();
    }

    private static SharePie pie(OrganizationId org, long amount) {
        return SharePie.of(Map.of(org, amount));
    }
}
