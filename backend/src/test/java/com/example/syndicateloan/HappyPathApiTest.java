package com.example.syndicateloan;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.shared.application.MutableClock;
import com.example.syndicateloan.support.Api;
import com.example.syndicateloan.support.IntegrationTest;
import com.example.syndicateloan.support.FormationSteps;
import com.example.syndicateloan.support.LendingSteps;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** 組成 → ドローダウン → 実行 → すべての返済 → 完済、の一本道を HTTP で通す。 */
@IntegrationTest
class HappyPathApiTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    MutableClock clock;

    Api api;

    @BeforeEach
    void setUp() {
        api = new Api(mvc);
        clock.setToday(LocalDate.of(2026, 12, 1));
    }

    @Test
    void formation_drawdown_execution_and_every_repayment_complete_the_loan() {
        // 組成: 出資者 A 50 万・B 30 万、リード銀行 20 万で、コミットメント額 100 万
        FormationSteps formation = new FormationSteps(api);
        long facilityId = formation.fix(500_000, 300_000, 200_000);
        Api.Response deal = formation.view().expect(200);
        assertThat(deal.<String>read("$.status")).isEqualTo("FORMED");
        assertThat(deal.<String>read("$.facility.status")).isEqualTo("FIXED");
        assertThat(deal.<Integer>read("$.facility.commitmentAmount")).isEqualTo(1_000_000);
        assertThat(api.get("/api/facilities").expect(200).<List<Integer>>read("$[*].facilityId"))
                .contains((int) facilityId);

        // ドローダウン: 90 万を 2026-12-15 に、年 1.2% の元利均等 3 回。依頼額は持分で按分(45 万・27 万・18 万)
        LendingSteps lending = new LendingSteps(api, facilityId);
        lending.request(900_000, "1.2", "2026-12-15", 3, "EQUAL_INSTALLMENT", null).expect(200);
        long dd = lending.latestDrawdown();
        assertThat(lending.<Integer>contribution(dd, formation.investorA, "requestedAmount")).isEqualTo(450_000);
        assertThat(lending.<Integer>contribution(dd, formation.investorB, "requestedAmount")).isEqualTo(270_000);
        assertThat(lending.<Integer>contribution(dd, formation.lead, "requestedAmount")).isEqualTo(180_000);
        lending.answer(dd, formation.investorA, "ACCEPTED", 450_000, "APPROVE");
        lending.answer(dd, formation.investorB, "ACCEPTED", 270_000, "APPROVE");
        lending.answer(dd, formation.lead, "ACCEPTED", 180_000, "APPROVE");

        // 実行は実行日の当日だけ
        lending.execute(dd).rejected(409, "NOT_EXECUTION_DATE");
        clock.setToday(LocalDate.of(2026, 12, 15));
        Api.Response executed = lending.execute(dd).expect(200);
        assertThat(executed.<String>read("$.loan.status")).isEqualTo("DRAFT");
        assertThat(executed.<Integer>read("$.loan.outstandingPrincipal")).isEqualTo(900_000);
        assertThat(executed.<Integer>read("$.availableAmount")).isEqualTo(100_000);
        assertThat(executed.<List<String>>read("$.drawdowns[0].schedule[*].dueDate"))
                .containsExactly("2027-01-15", "2027-02-15", "2027-03-15");
        assertThat(executed.<List<Integer>>read("$.drawdowns[0].schedule[*].principal").stream()
                        .mapToLong(Integer::longValue)
                        .sum())
                .isEqualTo(900_000);

        // 返済: 各回の返済日に入金し、元本・利息をローンの持分で按分する
        List<Long> rows = lending.scheduleItems(dd);
        List<String> dueDates = List.of("2027-01-15", "2027-02-15", "2027-03-15");
        for (int k = 0; k < rows.size(); k++) {
            clock.setToday(LocalDate.parse(dueDates.get(k)));
            long due = lending.due(rows.get(k));
            Api.Response paid = lending.pay(rows.get(k), dueDates.get(k)).expect(200);
            String row = "$.drawdowns[0].schedule[" + k + "]";
            List<Integer> principal = paid.read(row + ".distributions[*].principal");
            List<Integer> interest = paid.read(row + ".distributions[*].interest");
            assertThat(principal.stream().mapToLong(Integer::longValue).sum()
                            + interest.stream().mapToLong(Integer::longValue).sum())
                    .isEqualTo(due);
            assertThat(paid.<String>read("$.loan.status")).isEqualTo(k == rows.size() - 1 ? "COMPLETED" : "ACTIVE");
        }

        Api.Response completed = lending.view().expect(200);
        assertThat(completed.<Integer>read("$.loan.outstandingPrincipal")).isEqualTo(0);
        assertThat(completed.<Integer>read("$.availableAmount")).isEqualTo(1_000_000);
        assertThat(completed.<List<Boolean>>read("$.drawdowns[0].schedule[*].paid")).containsOnly(true);
    }
}
