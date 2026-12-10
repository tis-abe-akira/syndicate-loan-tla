package com.example.syndicateloan;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.lending.application.OverdueCheckJob;
import com.example.syndicateloan.shared.application.MutableClock;
import com.example.syndicateloan.support.Api;
import com.example.syndicateloan.support.IntegrationTest;
import com.example.syndicateloan.support.FormationSteps;
import com.example.syndicateloan.support.LendingSteps;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * README 第 4 節の発見事項 F-1〜F-6 について、TLC が出した反例の手順を HTTP でそのまま送り、修正版の振る舞い
 * (反例の最後の手が拒まれるか、反例が詰まった先へ進めること)を確かめる。
 */
@IntegrationTest
class TlcCounterexampleApiTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    MutableClock clock;

    @Autowired
    OverdueCheckJob overdueCheckJob;

    Api api;

    @BeforeEach
    void setUp() {
        api = new Api(mvc);
        clock.setToday(LocalDate.of(2026, 12, 1));
    }

    /**
     * F-1(Formation_BugParticipation): 出資者が 1 で応諾 → 持分 1 で組成 → 稟議を起案 → 承認で FIXED → 参加を見送りに
     * 変える。修正版では、起案の後の回答の変更を拒み、FIXED の持分は応諾額で裏付けられたまま。同じ穴の
     * 「組成の後、起案の前に応諾額が下がる」経路は、起案のときの再検証で拒む。
     */
    @Test
    void F1_participation_cannot_change_after_the_formation_approval_is_submitted() {
        FormationSteps deal = new FormationSteps(api);
        deal.accept(deal.investorB, 1).expect(200);
        deal.form(Map.of(deal.investorB, 1L)).expect(200);
        deal.submit().expect(200);

        // 稟議の判断待ちのあいだも、承認で FIXED になった後も、回答は変えられない
        deal.declineParticipation(deal.investorB).rejected(409, "PARTICIPATION_LOCKED");
        deal.decide(deal.latestApproval(), "APPROVE").expect(200);
        deal.declineParticipation(deal.investorB).rejected(409, "PARTICIPATION_LOCKED");

        Api.Response view = deal.view().expect(200);
        assertThat(view.<String>read("$.facility.status")).isEqualTo("FIXED");
        assertThat(view.<List<Integer>>read("$.facility.shares[?(@.organizationId == " + deal.investorB + ")].amount"))
                .containsExactly(1);
        assertThat(view.<List<String>>read("$.participants[?(@.organizationId == " + deal.investorB + ")].status"))
                .containsExactly("ACCEPTED");
    }

    @Test
    void F1_shares_are_revalidated_against_current_commitments_when_submitting() {
        FormationSteps deal = new FormationSteps(api);
        deal.accept(deal.investorB, 2).expect(200);
        deal.form(Map.of(deal.investorB, 2L)).expect(200);
        // 組成の確定から起案までのあいだ(A8 で後日起案)に応諾額が下がる
        deal.accept(deal.investorB, 1).expect(200);

        deal.submit().rejected(422, "SHARES_NOT_BACKED");

        assertThat(deal.view().<String>read("$.status")).isEqualTo("PREPARING");
    }

    /**
     * F-2(Formation_BugDecline): 組成 → 稟議を起案(組成中)→ 謝絶 → 残っていた稟議が承認される。修正版では、謝絶で
     * 判断待ちの稟議を無効にするので承認は拒まれ、謝絶済みの融資案件に FIXED のファシリティはできない。
     */
    @Test
    void F2_approval_after_decline_does_not_fix_a_facility() {
        FormationSteps deal = new FormationSteps(api);
        deal.accept(deal.investorA, 1).expect(200);
        deal.form(Map.of(deal.investorA, 1L)).expect(200);
        deal.submit().expect(200);
        long approval = deal.latestApproval();

        api.post("/api/deals/" + deal.dealId + "/declination").expect(200);
        deal.decide(approval, "APPROVE").rejected(409, "FORMATION_APPROVAL_VOIDED");

        Api.Response view = deal.view().expect(200);
        assertThat(view.<String>read("$.status")).isEqualTo("DECLINED");
        assertThat(view.<Object>read("$.facility")).isNull();
        assertThat(view.<String>read("$.approvals[0].status")).isEqualTo("VOID");
    }

    /**
     * F-3(Drawdown_BugExcess): 引き出す額 1 を依頼(甲 0 / 乙 1)→ 乙が辞退 → 甲が 2 に増額 → 両方の稟議が承認され、
     * 合計 2 が引き出す額 1 を超える。修正版では、超えたときも指定し直せ(FixRespecify)、指定し直した後の合計が
     * 引き出す額に合うことを求め、実行まで進める。
     */
    @Test
    void F3_excess_contributions_can_be_respecified_and_executed() {
        FormationSteps formation = new FormationSteps(api);
        long a = formation.investorA;
        long b = formation.investorB;
        LendingSteps lending = new LendingSteps(api, formation.fix(2, 1, 0));
        lending.request(1, "1.5", "2026-12-01", 1, "BULLET_PAYMENT", Map.of(a, 0L, b, 1L)).expect(200);
        long dd = lending.latestDrawdown();
        lending.answer(dd, b, "DECLINED", 0, "APPROVE");
        lending.answer(dd, a, "INCREASED", 2, "APPROVE");

        // 反例の行き止まり: 合計 2 ≠ 1 で実行できない
        lending.execute(dd).rejected(409, "CONTRIBUTIONS_DO_NOT_MATCH_AMOUNT");
        // 指定し直した後の合計も引き出す額に合わせる(増やしすぎて再び超える道は閉じる)
        lending.respecify(dd, Map.of(a, 2L)).rejected(422, "RESPECIFIED_TOTAL_MISMATCH");
        lending.respecify(dd, Map.of(a, 1L)).expect(200);
        assertThat(lending.revision(dd, a)).isEqualTo(2);
        assertThat(lending.<String>contribution(dd, a, "answer")).isEqualTo("PENDING");

        lending.answer(dd, a, "ACCEPTED", 1, "APPROVE");
        Api.Response executed = lending.execute(dd).expect(200);
        assertThat(executed.<String>read("$.drawdowns[0].status")).isEqualTo("EXECUTED");
        assertThat(lending.loanShare(a)).isEqualTo(1);
        assertThat(lending.loanShare(b)).isEqualTo(0);
    }

    /**
     * F-4(Drawdown_BugRejected): 依頼 → 甲が応諾で稟議を起案 → 否決。修正版では、否決で甲の回答は辞退(0)で確定し
     * (FixRejectedAnswer)、乙の回答がそろえば指定し直しで実行まで進める。古い版で起案し直すことはできない(BR-005)。
     */
    @Test
    void F4_rejected_answer_is_confirmed_as_declined_and_the_drawdown_can_proceed() {
        FormationSteps formation = new FormationSteps(api);
        long a = formation.investorA;
        long b = formation.investorB;
        LendingSteps lending = new LendingSteps(api, formation.fix(2, 2, 0));
        lending.request(2, "1.5", "2026-12-01", 1, "BULLET_PAYMENT", null).expect(200);
        long dd = lending.latestDrawdown();
        assertThat(lending.<Integer>contribution(dd, a, "requestedAmount")).isEqualTo(1);

        lending.answer(dd, a, "ACCEPTED", 1, "REJECT");
        assertThat(lending.<String>contribution(dd, a, "answer")).isEqualTo("DECLINED");
        assertThat(lending.<Integer>contribution(dd, a, "answeredAmount")).isEqualTo(0);
        lending.draft(dd, a, "ACCEPTED", 1, 1).rejected(409, "ANSWER_ALREADY_CONFIRMED");

        lending.answer(dd, b, "ACCEPTED", 1, "APPROVE");
        lending.respecify(dd, Map.of(b, 2L)).expect(200);
        lending.draft(dd, b, "ACCEPTED", 2, 1).rejected(409, "REVISION_MISMATCH");
        lending.answer(dd, b, "ACCEPTED", 2, "APPROVE");

        lending.execute(dd).expect(200);
        assertThat(lending.loanShare(a)).isEqualTo(0);
        assertThat(lending.loanShare(b)).isEqualTo(2);
    }

    /** F-4 の差し戻し: 差し戻された参加金融機関は、同じ版で修正して起案し直せる(FixRejectedAnswer)。 */
    @Test
    void F4_remanded_answer_can_be_drafted_again() {
        FormationSteps formation = new FormationSteps(api);
        long a = formation.investorA;
        LendingSteps lending = new LendingSteps(api, formation.fix(2, 2, 0));
        lending.request(2, "1.5", "2026-12-01", 1, "BULLET_PAYMENT", null).expect(200);
        long dd = lending.latestDrawdown();

        lending.draft(dd, a, "ACCEPTED", 1, 1).expect(200);
        lending.draft(dd, a, "ACCEPTED", 1, 1).rejected(409, "APPROVAL_IN_PROGRESS");
        lending.decide(lending.latestApproval(dd, a), "REMAND").expect(200);
        assertThat(lending.<String>contribution(dd, a, "answer")).isEqualTo("PENDING");
        assertThat(lending.<Boolean>contribution(dd, a, "canDraft")).isTrue();

        lending.answer(dd, a, "ACCEPTED", 1, "APPROVE");
        assertThat(lending.<String>contribution(dd, a, "answer")).isEqualTo("ACCEPTED");
    }

    /**
     * F-5(Repayment_BugCompleted / Repayment_BugStranded): バレット返済(2 回)を実行 → 2 か月たち両方の返済日が来る →
     * 最終回を先に記録すると、利息の行を残して完済になる。修正版では、古い行から順にしか記録できず(FixPayInOrder)、
     * 順に払えば全行が入金済みで完済になる。
     */
    @Test
    void F5_payments_are_recorded_in_order_so_completion_means_settled() {
        FormationSteps formation = new FormationSteps(api);
        LendingSteps lending = new LendingSteps(api, formation.fix(600_000, 400_000, 0));
        lending.request(1_000_000, "1.5", "2026-12-01", 2, "BULLET_PAYMENT", null).expect(200);
        long dd = lending.latestDrawdown();
        lending.answer(dd, formation.investorA, "ACCEPTED", 600_000, "APPROVE");
        lending.answer(dd, formation.investorB, "ACCEPTED", 400_000, "APPROVE");
        lending.execute(dd).expect(200);
        List<Long> rows = lending.scheduleItems(dd);
        assertThat(rows).hasSize(2);

        clock.setToday(LocalDate.of(2027, 2, 1));
        lending.pay(rows.get(1), "2027-02-01").rejected(409, "EARLIER_ROW_UNPAID");
        assertThat(lending.view().<String>read("$.loan.status")).isEqualTo("DRAFT");

        lending.pay(rows.get(0), "2027-02-01").expect(200);
        Api.Response done = lending.pay(rows.get(1), "2027-02-01").expect(200);
        assertThat(done.<String>read("$.loan.status")).isEqualTo("COMPLETED");
        assertThat(done.<List<Boolean>>read("$.drawdowns[0].schedule[*].paid")).containsOnly(true);
        assertThat(done.<Integer>read("$.loan.outstandingPrincipal")).isEqualTo(0);
    }

    /**
     * F-6(Repayment_BugOverdue): 実行(DRAFT)→ 入金のないまま返済日を過ぎる。修正版では、DRAFT のローンも遅延に
     * なる(FixOverdue)。画面からの判定でも、日次の処理でも。
     */
    @Test
    void F6_loan_overdue_before_its_first_payment_is_detected() {
        LendingSteps byEndpoint = executedBullet();
        LendingSteps byJob = executedBullet();
        assertThat(byEndpoint.view().<String>read("$.loan.status")).isEqualTo("DRAFT");

        clock.setToday(LocalDate.of(2027, 1, 2));
        Api.Response checked = byEndpoint.overdueCheck().expect(200);
        assertThat(checked.<String>read("$.loan.status")).isEqualTo("OVERDUE");
        assertThat(checked.<Boolean>read("$.drawdowns[0].schedule[0].overdue")).isTrue();

        overdueCheckJob.run();
        assertThat(byJob.view().<String>read("$.loan.status")).isEqualTo("OVERDUE");
        // 何度動かしても変わらない(日次の処理の冪等性)
        overdueCheckJob.run();
        assertThat(byJob.view().<String>read("$.loan.status")).isEqualTo("OVERDUE");
    }

    /** 1,000,000 円を 2 回のバレット返済で、今日(2026-12-01)実行したファシリティの貸出。 */
    private LendingSteps executedBullet() {
        FormationSteps formation = new FormationSteps(api);
        LendingSteps lending = new LendingSteps(api, formation.fix(600_000, 400_000, 0));
        lending.request(1_000_000, "1.5", "2026-12-01", 2, "BULLET_PAYMENT", null).expect(200);
        long dd = lending.latestDrawdown();
        lending.answer(dd, formation.investorA, "ACCEPTED", 600_000, "APPROVE");
        lending.answer(dd, formation.investorB, "ACCEPTED", 400_000, "APPROVE");
        lending.execute(dd).expect(200);
        return lending;
    }
}
