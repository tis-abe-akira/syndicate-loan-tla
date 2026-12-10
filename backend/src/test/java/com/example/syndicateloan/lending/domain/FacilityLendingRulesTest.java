package com.example.syndicateloan.lending.domain;

import static com.example.syndicateloan.shared.domain.ErrorCode.AMOUNT_EXCEEDS_AVAILABLE;
import static com.example.syndicateloan.shared.domain.ErrorCode.ANSWERS_PENDING;
import static com.example.syndicateloan.shared.domain.ErrorCode.ANSWER_ALREADY_CONFIRMED;
import static com.example.syndicateloan.shared.domain.ErrorCode.APPROVAL_IN_PROGRESS;
import static com.example.syndicateloan.shared.domain.ErrorCode.APPROVAL_NOT_FOUND;
import static com.example.syndicateloan.shared.domain.ErrorCode.APPROVAL_NOT_IN_REVIEW;
import static com.example.syndicateloan.shared.domain.ErrorCode.CONTRIBUTIONS_DO_NOT_MATCH_AMOUNT;
import static com.example.syndicateloan.shared.domain.ErrorCode.CONTRIBUTIONS_MATCH_AMOUNT;
import static com.example.syndicateloan.shared.domain.ErrorCode.DRAWDOWN_ALREADY_REQUESTED;
import static com.example.syndicateloan.shared.domain.ErrorCode.DRAWDOWN_DATE_OUT_OF_RANGE;
import static com.example.syndicateloan.shared.domain.ErrorCode.DRAWDOWN_NOT_FOUND;
import static com.example.syndicateloan.shared.domain.ErrorCode.DRAWDOWN_NOT_REQUESTED;
import static com.example.syndicateloan.shared.domain.ErrorCode.EARLIER_ROW_UNPAID;
import static com.example.syndicateloan.shared.domain.ErrorCode.EXCEEDS_ROOM;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_ANSWER;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_DRAWDOWN_TERMS;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_RECEIVED_DATE;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_SPLIT;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_TRANSITION;
import static com.example.syndicateloan.shared.domain.ErrorCode.NOT_A_LENDER;
import static com.example.syndicateloan.shared.domain.ErrorCode.NOT_EXECUTION_DATE;
import static com.example.syndicateloan.shared.domain.ErrorCode.PAYMENT_AMOUNT_MISMATCH;
import static com.example.syndicateloan.shared.domain.ErrorCode.RESPECIFIED_TOTAL_MISMATCH;
import static com.example.syndicateloan.shared.domain.ErrorCode.REVISION_MISMATCH;
import static com.example.syndicateloan.shared.domain.ErrorCode.ROW_ALREADY_PAID;
import static com.example.syndicateloan.shared.domain.ErrorCode.ROW_NOT_DUE;
import static com.example.syndicateloan.shared.domain.ErrorCode.SCHEDULE_ITEM_NOT_FOUND;
import static com.example.syndicateloan.shared.domain.ErrorCode.SPLIT_EXCEEDS_ROOM;
import static com.example.syndicateloan.support.Rejection.assertRejected;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.shared.domain.ApprovalDecision;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.Result;
import com.example.syndicateloan.shared.domain.SharePie;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/**
 * ファシリティの貸出の各操作のガード(UC-016〜UC-019)を、拒む理由のエラーコードと境界の値まで確かめる。不変条件は
 * {@link LendingPropertyTest} が確かめる。こちらは、画面に返す「なぜできないか」と、遅延からの戻り方を確かめる。
 *
 * <p>ファシリティの持分は A 600・B 400。今日は引き出せる期間の初日。年 12%(月 1%)のバレット返済を使う。
 */
class FacilityLendingRulesTest {

    static final OrganizationId A = new OrganizationId(1);
    static final OrganizationId B = new OrganizationId(2);
    static final OrganizationId OUTSIDER = new OrganizationId(9);
    static final LocalDate TODAY = LocalDate.of(2027, 1, 1);
    static final LocalDate END = LocalDate.of(2027, 12, 31);
    static final LocalDateTime NOW = LocalDateTime.of(2027, 1, 1, 9, 0);
    static final Optional<SharePie> PRORATED = Optional.empty();

    final AtomicLong counter = new AtomicLong(100);
    final IdGenerator ids = counter::incrementAndGet;

    // ------------------------------------------------------------------ 依頼(UC-016)

    @Test
    void terms_are_validated_at_their_bounds() {
        assertThat(terms(0, "12", 2, RepaymentMethod.BULLET_PAYMENT).validate()).isPresent();
        assertThat(terms(1, "12", 2, RepaymentMethod.BULLET_PAYMENT).validate()).isEmpty();
        assertThat(terms(1000, "12", 0, RepaymentMethod.BULLET_PAYMENT).validate()).isPresent();
        assertThat(terms(1000, "12", 1, RepaymentMethod.BULLET_PAYMENT).validate()).isEmpty();
        assertThat(terms(1000, "12", 600, RepaymentMethod.BULLET_PAYMENT).validate()).isEmpty();
        assertThat(terms(1000, "12", 601, RepaymentMethod.BULLET_PAYMENT).validate()).isPresent();
        assertThat(terms(1000, "-0.000001", 2, RepaymentMethod.BULLET_PAYMENT).validate()).isPresent();
        assertThat(terms(1000, "0", 2, RepaymentMethod.BULLET_PAYMENT).validate()).isEmpty();
        assertThat(terms(1000, "100", 2, RepaymentMethod.BULLET_PAYMENT).validate()).isEmpty();
        assertThat(terms(1000, "100.000001", 2, RepaymentMethod.BULLET_PAYMENT).validate()).isPresent();
        assertThat(terms(1000, "1.0000001", 2, RepaymentMethod.BULLET_PAYMENT).validate()).isPresent();
        assertThat(terms(1000, "1.000001", 2, RepaymentMethod.BULLET_PAYMENT).validate()).isEmpty();
        assertThat(terms(1000, "1.50000000", 2, RepaymentMethod.BULLET_PAYMENT).validate()).isEmpty();
        // 元利均等は引き出す額 ≧ 返済回数。バレットにはこの制約がない
        assertThat(terms(5, "12", 6, RepaymentMethod.EQUAL_INSTALLMENT).validate()).isPresent();
        assertThat(terms(6, "12", 6, RepaymentMethod.EQUAL_INSTALLMENT).validate()).isEmpty();
        assertThat(terms(5, "12", 6, RepaymentMethod.BULLET_PAYMENT).validate()).isEmpty();

        assertRejected(
                fresh().requestDrawdown(ids, terms(0, "12", 2, RepaymentMethod.BULLET_PAYMENT), PRORATED, TODAY),
                INVALID_DRAWDOWN_TERMS);
    }

    @Test
    void request_stays_within_the_available_amount_and_the_period() {
        FacilityLending s = fresh();
        assertRejected(s.requestDrawdown(ids, bullet(1001, 2), PRORATED, TODAY), AMOUNT_EXCEEDS_AVAILABLE);
        assertThat(s.requestDrawdown(ids, bullet(1000, 2), PRORATED, TODAY)).isInstanceOf(Result.Ok.class);

        // 今日より前、期間の初日より前、期間の末日より後は拒む。末日はよい
        assertRejected(s.requestDrawdown(ids, bullet(100, 2, TODAY.plusDays(4)), PRORATED, TODAY.plusDays(5)),
                DRAWDOWN_DATE_OUT_OF_RANGE);
        assertRejected(s.requestDrawdown(ids, bullet(100, 2, TODAY.minusDays(1)), PRORATED, TODAY.minusDays(5)),
                DRAWDOWN_DATE_OUT_OF_RANGE);
        assertRejected(s.requestDrawdown(ids, bullet(100, 2, END.plusDays(1)), PRORATED, TODAY),
                DRAWDOWN_DATE_OUT_OF_RANGE);
        assertThat(s.requestDrawdown(ids, bullet(100, 2, END), PRORATED, TODAY)).isInstanceOf(Result.Ok.class);

        FacilityLending requested = request(s, 500);
        assertRejected(requested.requestDrawdown(ids, bullet(100, 2), PRORATED, TODAY), DRAWDOWN_ALREADY_REQUESTED);
    }

    @Test
    void request_splits_by_shares_or_by_an_explicit_split_within_room() {
        Drawdown prorated = last(request(fresh(), 500));
        assertThat(prorated.contributions().get(A)).isEqualTo(Contribution.pending(300, 1));
        assertThat(prorated.contributions().get(B)).isEqualTo(Contribution.pending(200, 1));

        FacilityLending s = fresh();
        assertRejected(s.requestDrawdown(ids, bullet(700, 2), split(OUTSIDER, 700), TODAY), INVALID_SPLIT);
        assertRejected(s.requestDrawdown(ids, bullet(700, 2), split(A, 600), TODAY), INVALID_SPLIT);
        assertRejected(s.requestDrawdown(ids, bullet(700, 2), split(A, 700), TODAY), SPLIT_EXCEEDS_ROOM);

        Drawdown explicit = last(s.requestDrawdown(ids, bullet(700, 2), Optional.of(pie(600, 100)), TODAY)
                .orElseThrow());
        assertThat(explicit.contributions().get(A).requestedAmount()).isEqualTo(600);
        assertThat(explicit.contributions().get(B).requestedAmount()).isEqualTo(100);
    }

    // ------------------------------------------------------------------ 回答の稟議(UC-017)

    @Test
    void draft_answers_the_current_revision_within_room() {
        FacilityLending s = request(fresh(), 500);
        long dd = last(s).id();
        assertRejected(s.draftAnswer(ids, dd + 1000, A, ContributionAnswer.ACCEPTED, 300, 1, NOW), DRAWDOWN_NOT_FOUND);
        assertRejected(s.draftAnswer(ids, dd, OUTSIDER, ContributionAnswer.ACCEPTED, 300, 1, NOW), NOT_A_LENDER);
        assertRejected(s.draftAnswer(ids, dd, A, ContributionAnswer.ACCEPTED, 300, 2, NOW), REVISION_MISMATCH);
        assertRejected(s.draftAnswer(ids, dd, A, ContributionAnswer.ACCEPTED, 299, 1, NOW), INVALID_ANSWER);
        assertRejected(s.draftAnswer(ids, dd, A, ContributionAnswer.INCREASED, 300, 1, NOW), INVALID_ANSWER);
        assertRejected(s.draftAnswer(ids, dd, A, ContributionAnswer.INCREASED, 601, 1, NOW), EXCEEDS_ROOM);
        assertThat(s.draftAnswer(ids, dd, A, ContributionAnswer.INCREASED, 600, 1, NOW)).isInstanceOf(Result.Ok.class);

        FacilityLending drafted = s.draftAnswer(ids, dd, A, ContributionAnswer.ACCEPTED, 300, 1, NOW).orElseThrow();
        ContributionApproval approval = last(drafted).approvals().getLast();
        assertThat(approval.status()).isEqualTo(ContributionApprovalStatus.IN_REVIEW);
        assertThat(approval.submittedAt()).isEqualTo(NOW);
        assertRejected(drafted.draftAnswer(ids, dd, A, ContributionAnswer.ACCEPTED, 300, 1, NOW), APPROVAL_IN_PROGRESS);

        FacilityLending confirmed = decide(drafted, A, ApprovalDecision.APPROVE);
        assertRejected(confirmed.draftAnswer(ids, dd, A, ContributionAnswer.ACCEPTED, 300, 1, NOW),
                ANSWER_ALREADY_CONFIRMED);
        assertRejected(s.cancel(dd).orElseThrow().draftAnswer(ids, dd, A, ContributionAnswer.ACCEPTED, 300, 1, NOW),
                DRAWDOWN_NOT_REQUESTED);
    }

    @Test
    void approve_confirms_reject_declines_and_remand_reopens() {
        FacilityLending s = request(fresh(), 500);
        FacilityLending drafted = draft(s, A, ContributionAnswer.ACCEPTED, 300);
        long approval = last(drafted).approvals().getLast().id();
        assertRejected(drafted.decideContributionApproval(approval + 1000, ApprovalDecision.APPROVE, NOW),
                APPROVAL_NOT_FOUND);

        FacilityLending approved = drafted.decideContributionApproval(approval, ApprovalDecision.APPROVE, NOW)
                .orElseThrow();
        assertThat(last(approved).contributions().get(A))
                .isEqualTo(new Contribution(300, 1, ContributionAnswer.ACCEPTED, 300));
        assertThat(last(approved).approvals().getLast())
                .extracting(ContributionApproval::status, ContributionApproval::applied, ContributionApproval::decidedAt)
                .containsExactly(ContributionApprovalStatus.APPROVED, true, NOW);
        assertRejected(approved.decideContributionApproval(approval, ApprovalDecision.REJECT, NOW),
                APPROVAL_NOT_IN_REVIEW);

        FacilityLending rejected = drafted.decideContributionApproval(approval, ApprovalDecision.REJECT, NOW)
                .orElseThrow();
        assertThat(last(rejected).contributions().get(A))
                .isEqualTo(new Contribution(300, 1, ContributionAnswer.DECLINED, 0));
        assertThat(last(rejected).approvals().getLast())
                .extracting(ContributionApproval::status, ContributionApproval::applied)
                .containsExactly(ContributionApprovalStatus.REJECTED, true);

        FacilityLending remanded = drafted.decideContributionApproval(approval, ApprovalDecision.REMAND, NOW)
                .orElseThrow();
        assertThat(last(remanded).contributions().get(A).isPending()).isTrue();
        assertThat(last(remanded).canDraft(A)).isTrue();
        assertThat(last(remanded).approvals().getLast())
                .extracting(ContributionApproval::status, ContributionApproval::applied)
                .containsExactly(ContributionApprovalStatus.REMANDED, false);
    }

    @Test
    void approval_after_cancel_is_recorded_but_does_not_confirm() {
        FacilityLending drafted = draft(request(fresh(), 500), A, ContributionAnswer.ACCEPTED, 300);
        Drawdown dd = last(drafted);
        FacilityLending cancelled = drafted.cancel(dd.id()).orElseThrow();

        FacilityLending approved = cancelled.decideContributionApproval(
                        dd.approvals().getLast().id(), ApprovalDecision.APPROVE, NOW)
                .orElseThrow();
        assertThat(last(approved).contributions().get(A).isPending()).isTrue();
        assertThat(last(approved).approvals().getLast())
                .extracting(ContributionApproval::status, ContributionApproval::applied)
                .containsExactly(ContributionApprovalStatus.APPROVED, false);
    }

    // ------------------------------------------------------------------ 指定し直し・実行・取消(UC-018)

    @Test
    void respecify_needs_settled_answers_that_miss_the_amount() {
        FacilityLending pending = request(fresh(), 500);
        long dd = last(pending).id();
        assertRejected(pending.respecify(dd + 1000, Map.of(A, 300L)), DRAWDOWN_NOT_FOUND);
        assertRejected(pending.respecify(dd, Map.of(A, 300L)), ANSWERS_PENDING);
        FacilityLending matching = answer(answer(pending, A, ContributionAnswer.ACCEPTED, 300), B,
                ContributionAnswer.ACCEPTED, 200);
        assertRejected(matching.respecify(dd, Map.of(A, 300L)), CONTRIBUTIONS_MATCH_AMOUNT);

        // A が 600 に増額して合計 800 > 500(F-3)
        FacilityLending excess = answer(answer(pending, A, ContributionAnswer.INCREASED, 600), B,
                ContributionAnswer.ACCEPTED, 200);
        assertRejected(excess.respecify(dd, Map.of()), INVALID_SPLIT);
        assertRejected(excess.respecify(dd, Map.of(OUTSIDER, 300L)), INVALID_SPLIT);
        assertRejected(excess.respecify(dd, Map.of(A, -1L)), EXCEEDS_ROOM);
        assertRejected(excess.respecify(dd, Map.of(A, 601L)), EXCEEDS_ROOM);
        assertRejected(excess.respecify(dd, Map.of(A, 600L)), RESPECIFIED_TOTAL_MISMATCH);

        // 変えない B の確定額 200 + A の新しい依頼額 300 = 500。A の 600 は数えない
        FacilityLending respecified = excess.respecify(dd, Map.of(A, 300L)).orElseThrow();
        assertThat(last(respecified).contributions().get(A)).isEqualTo(Contribution.pending(300, 2));
        assertThat(last(respecified).contributions().get(B))
                .isEqualTo(new Contribution(200, 1, ContributionAnswer.ACCEPTED, 200));
        assertRejected(excess.cancel(dd).orElseThrow().respecify(dd, Map.of(A, 300L)), DRAWDOWN_NOT_REQUESTED);
    }

    @Test
    void execute_on_the_drawdown_date_with_matching_answers_builds_the_loan_and_schedule() {
        FacilityLending pending = request(fresh(), 500);
        long dd = last(pending).id();
        assertRejected(pending.execute(ids, dd + 1000, TODAY, NOW), DRAWDOWN_NOT_FOUND);
        assertRejected(pending.execute(ids, dd, TODAY, NOW), ANSWERS_PENDING);
        FacilityLending short_ = answer(answer(pending, A, ContributionAnswer.DECLINED, 0), B,
                ContributionAnswer.ACCEPTED, 200);
        assertRejected(short_.execute(ids, dd, TODAY, NOW), CONTRIBUTIONS_DO_NOT_MATCH_AMOUNT);

        FacilityLending answered = acceptAll(pending);
        assertRejected(answered.execute(ids, dd, TODAY.plusDays(1), NOW), NOT_EXECUTION_DATE);
        FacilityLending executed = answered.execute(ids, dd, TODAY, NOW).orElseThrow();
        assertThat(executed.loan().orElseThrow().status()).isEqualTo(LoanStatus.DRAFT);
        assertThat(executed.loanShares()).isEqualTo(pie(300, 200));
        assertThat(executed.available()).isEqualTo(500);
        assertThat(executed.room(A)).isEqualTo(300);
        assertThat(last(executed).status()).isEqualTo(DrawdownStatus.EXECUTED);
        assertThat(last(executed).executedAt()).isEqualTo(NOW);
        assertThat(last(executed).schedule())
                .extracting(ScheduleItem::installmentNo, ScheduleItem::dueDate, ScheduleItem::principal,
                        ScheduleItem::interest)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, LocalDate.of(2027, 2, 1), 0L, 5L),
                        org.assertj.core.groups.Tuple.tuple(2, LocalDate.of(2027, 3, 1), 500L, 5L));
        assertRejected(executed.execute(ids, dd, TODAY, NOW), INVALID_TRANSITION);
        assertRejected(answered.cancel(dd).orElseThrow().execute(ids, dd, TODAY, NOW), INVALID_TRANSITION);
    }

    @Test
    void executing_into_a_completed_loan_makes_it_active_again() {
        FacilityLending completed = payAll(executed(1000, 1), LocalDate.of(2027, 2, 1));
        assertThat(completed.loan().orElseThrow().status()).isEqualTo(LoanStatus.COMPLETED);

        LocalDate later = LocalDate.of(2027, 2, 1);
        FacilityLending requested =
                acceptAll(completed.requestDrawdown(ids, bullet(500, 1, later), PRORATED, later).orElseThrow());
        FacilityLending again = requested.execute(ids, last(requested).id(), later, NOW).orElseThrow();
        assertThat(again.loan().orElseThrow().status()).isEqualTo(LoanStatus.ACTIVE);
        assertThat(again.loanShares()).isEqualTo(pie(300, 200));
    }

    @Test
    void cancel_only_a_requested_drawdown() {
        FacilityLending s = request(fresh(), 500);
        long dd = last(s).id();
        assertRejected(s.cancel(dd + 1000), DRAWDOWN_NOT_FOUND);
        assertThat(last(s.cancel(dd).orElseThrow()).status()).isEqualTo(DrawdownStatus.CANCELLED);
        FacilityLending executed = executed(1000, 2);
        assertRejected(executed.cancel(last(executed).id()), INVALID_TRANSITION);
    }

    // ------------------------------------------------------------------ 入金と遅延(UC-019、FR-017)

    @Test
    void payment_is_for_a_due_row_in_order_with_the_exact_amount() {
        FacilityLending s = executed(1000, 2); // 1 回目: 元本 0・利息 10(2/1)、2 回目: 元本 1000・利息 10(3/1)
        List<ScheduleItem> rows = last(s).schedule();
        long first = rows.get(0).id();
        long second = rows.get(1).id();
        LocalDate march = LocalDate.of(2027, 3, 1);

        assertRejected(s.recordPayment(ids, second + 1000, march, 10, march, NOW), SCHEDULE_ITEM_NOT_FOUND);
        assertRejected(s.recordPayment(ids, first, TODAY, 10, TODAY, NOW), ROW_NOT_DUE);
        assertRejected(s.recordPayment(ids, second, march, 1010, march, NOW), EARLIER_ROW_UNPAID);
        assertRejected(s.recordPayment(ids, first, march, 9, march, NOW), PAYMENT_AMOUNT_MISMATCH);
        assertRejected(s.recordPayment(ids, first, march.plusDays(1), 10, march, NOW), INVALID_RECEIVED_DATE);
        assertRejected(s.recordPayment(ids, first, TODAY.minusDays(1), 10, march, NOW), INVALID_RECEIVED_DATE);

        FacilityLending paid = s.recordPayment(ids, first, march, 10, march, NOW).orElseThrow();
        Repayment repayment = last(paid).schedule().get(0).repayment().orElseThrow();
        assertThat(repayment.interestDistribution()).isEqualTo(pie(6, 4));
        assertThat(repayment.principalDistribution()).isEqualTo(pie(0, 0));
        assertThat(repayment.receivedOn()).isEqualTo(march);
        assertThat(paid.loan().orElseThrow().status()).isEqualTo(LoanStatus.ACTIVE);
        assertRejected(paid.recordPayment(ids, first, march, 10, march, NOW), ROW_ALREADY_PAID);

        FacilityLending completed = paid.recordPayment(ids, second, march, 1010, march, NOW).orElseThrow();
        assertThat(completed.loan().orElseThrow().status()).isEqualTo(LoanStatus.COMPLETED);
        assertThat(completed.loanShares()).isEqualTo(pie(0, 0));
        assertThat(completed.available()).isEqualTo(1000);
    }

    @Test
    void overdue_loan_returns_to_active_once_no_overdue_row_remains() {
        FacilityLending s = executed(1000, 3); // 返済日は 2/1・3/1・4/1
        LocalDate today = LocalDate.of(2027, 3, 2);
        List<ScheduleItem> rows = last(s).schedule();

        FacilityLending overdue = s.markOverdue(today).orElseThrow();
        assertThat(overdue.loan().orElseThrow().status()).isEqualTo(LoanStatus.OVERDUE);

        FacilityLending stillOverdue = overdue.recordPayment(ids, rows.get(0).id(), today, 10, today, NOW)
                .orElseThrow();
        assertThat(stillOverdue.loan().orElseThrow().status()).isEqualTo(LoanStatus.OVERDUE);

        FacilityLending recovered = stillOverdue.recordPayment(ids, rows.get(1).id(), today, 10, today, NOW)
                .orElseThrow();
        assertThat(recovered.loan().orElseThrow().status()).isEqualTo(LoanStatus.ACTIVE);
    }

    @Test
    void mark_overdue_only_after_the_due_date_and_is_idempotent() {
        FacilityLending noLoan = fresh();
        assertThat(noLoan.markOverdue(END).orElseThrow()).isSameAs(noLoan);

        FacilityLending s = executed(1000, 2);
        LocalDate due = LocalDate.of(2027, 2, 1);
        assertThat(s.hasOverdue(due)).isFalse();
        assertThat(s.markOverdue(due).orElseThrow()).isSameAs(s);
        assertThat(s.hasOverdue(due.plusDays(1))).isTrue();
        FacilityLending overdue = s.markOverdue(due.plusDays(1)).orElseThrow();
        assertThat(overdue.loan().orElseThrow().status()).isEqualTo(LoanStatus.OVERDUE);
        assertThat(overdue.markOverdue(due.plusDays(1)).orElseThrow()).isSameAs(overdue);

        FacilityLending completed = payAll(s, LocalDate.of(2027, 3, 1));
        assertThat(completed.markOverdue(END).orElseThrow()).isSameAs(completed);
    }

    // ------------------------------------------------------------------ 組み立て

    private FacilityLending fresh() {
        return new FacilityLending(10, 0, TODAY, END, pie(600, 400), Optional.empty(), List.of());
    }

    private static DrawdownTerms terms(long amount, String rate, int months, RepaymentMethod method) {
        return new DrawdownTerms(amount, new BigDecimal(rate), TODAY, months, method);
    }

    private static DrawdownTerms bullet(long amount, int months) {
        return bullet(amount, months, TODAY);
    }

    private static DrawdownTerms bullet(long amount, int months, LocalDate date) {
        return new DrawdownTerms(amount, new BigDecimal("12"), date, months, RepaymentMethod.BULLET_PAYMENT);
    }

    private FacilityLending request(FacilityLending s, long amount) {
        return s.requestDrawdown(ids, bullet(amount, 2), PRORATED, TODAY).orElseThrow();
    }

    private FacilityLending draft(FacilityLending s, OrganizationId lender, ContributionAnswer answer, long amount) {
        Drawdown dd = last(s);
        int revision = dd.contributions().get(lender).requestRevision();
        return s.draftAnswer(ids, dd.id(), lender, answer, amount, revision, NOW).orElseThrow();
    }

    private static FacilityLending decide(FacilityLending s, OrganizationId lender, ApprovalDecision decision) {
        ContributionApproval approval = last(s).currentApprovals(lender).getLast();
        return s.decideContributionApproval(approval.id(), decision, NOW).orElseThrow();
    }

    private FacilityLending answer(FacilityLending s, OrganizationId lender, ContributionAnswer answer, long amount) {
        return decide(draft(s, lender, answer, amount), lender, ApprovalDecision.APPROVE);
    }

    private FacilityLending acceptAll(FacilityLending s) {
        for (OrganizationId lender : List.of(A, B)) {
            s = answer(s, lender, ContributionAnswer.ACCEPTED, last(s).contributions().get(lender).requestedAmount());
        }
        return s;
    }

    /** 今日、引き出す額を持分で按分して全員が応諾し、実行したもの(年 12% のバレット返済)。 */
    private FacilityLending executed(long amount, int months) {
        FacilityLending s =
                acceptAll(fresh().requestDrawdown(ids, bullet(amount, months), PRORATED, TODAY).orElseThrow());
        return s.execute(ids, last(s).id(), TODAY, NOW).orElseThrow();
    }

    /** 最後のドローダウンの未入金の行を、today にすべて順に払う。 */
    private FacilityLending payAll(FacilityLending s, LocalDate today) {
        for (ScheduleItem item : last(s).schedule()) {
            if (!item.isPaid()) {
                s = s.recordPayment(ids, item.id(), today, item.principal() + item.interest(), today, NOW)
                        .orElseThrow();
            }
        }
        return s;
    }

    private static Drawdown last(FacilityLending s) {
        return s.drawdowns().getLast();
    }

    private static SharePie pie(long a, long b) {
        return SharePie.of(Map.of(A, a, B, b));
    }

    private static Optional<SharePie> split(OrganizationId org, long amount) {
        return Optional.of(SharePie.of(Map.of(org, amount)));
    }
}
