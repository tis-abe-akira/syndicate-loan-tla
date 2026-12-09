package com.example.syndicateloan.lending.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.lending.domain.RepaymentSchedule.Installment;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Assume;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.time.api.Dates;
import org.junit.jupiter.api.Test;

/**
 * 返済予定表(UC-018 BR-005〜BR-008)。数値例の期待値は、仕様の式を有理数で計算して求めた(実装の計算は使わない)。
 */
class RepaymentScheduleTest {

    static final LocalDate DRAWDOWN = LocalDate.of(2027, 1, 15);

    @Test
    void equal_installment_pays_a_constant_amount_and_the_rest_at_the_end() {
        // 1,000,000 円、年利 12%(月利 1%)、12 回。支払額 = 88,848.79 の切り上げ = 88,849
        List<Installment> rows =
                RepaymentSchedule.build(1_000_000, new BigDecimal("12"), 12, RepaymentMethod.EQUAL_INSTALLMENT, DRAWDOWN);

        assertThat(rows).hasSize(12);
        assertThat(rows.get(0)).isEqualTo(new Installment(1, LocalDate.of(2027, 2, 15), 78_849, 10_000));
        assertThat(rows.get(1)).isEqualTo(new Installment(2, LocalDate.of(2027, 3, 15), 79_638, 9_211));
        assertThat(rows.get(11)).isEqualTo(new Installment(12, LocalDate.of(2028, 1, 15), 87_961, 879));
        assertThat(rows.subList(0, 11)).allSatisfy(r -> assertThat(r.principal() + r.interest()).isEqualTo(88_849));
    }

    @Test
    void equal_installment_with_a_fractional_rate() {
        List<Installment> rows = RepaymentSchedule.build(
                30_000_000, new BigDecimal("1.875"), 6, RepaymentMethod.EQUAL_INSTALLMENT, DRAWDOWN);

        assertThat(rows)
                .extracting(Installment::principal)
                .containsExactly(4_980_505L, 4_988_288L, 4_996_082L, 5_003_888L, 5_011_707L, 5_019_530L);
        assertThat(rows)
                .extracting(Installment::interest)
                .containsExactly(46_875L, 39_092L, 31_298L, 23_492L, 15_673L, 7_843L);
    }

    @Test
    void equal_installment_at_zero_rate_rounds_the_payment_up() {
        List<Installment> rows =
                RepaymentSchedule.build(100, BigDecimal.ZERO, 3, RepaymentMethod.EQUAL_INSTALLMENT, DRAWDOWN);

        assertThat(rows).extracting(Installment::principal).containsExactly(34L, 34L, 32L);
        assertThat(rows).extracting(Installment::interest).containsExactly(0L, 0L, 0L);
        // 割り切れるときは切り上げない
        assertThat(RepaymentSchedule.build(90, BigDecimal.ZERO, 3, RepaymentMethod.EQUAL_INSTALLMENT, DRAWDOWN))
                .extracting(Installment::principal)
                .containsExactly(30L, 30L, 30L);
    }

    @Test
    void bullet_pays_interest_monthly_and_the_whole_principal_at_the_end() {
        // 月利 = 1.5% ÷ 12 = 0.125%。利息 = 1,000,000 × 0.00125 = 1,250
        List<Installment> rows =
                RepaymentSchedule.build(1_000_000, new BigDecimal("1.5"), 3, RepaymentMethod.BULLET_PAYMENT, DRAWDOWN);

        assertThat(rows).extracting(Installment::principal).containsExactly(0L, 0L, 1_000_000L);
        assertThat(rows).extracting(Installment::interest).containsExactly(1_250L, 1_250L, 1_250L);
    }

    @Test
    void due_dates_fall_back_to_the_month_end_when_the_day_is_missing() {
        List<Installment> rows = RepaymentSchedule.build(
                3, BigDecimal.ZERO, 3, RepaymentMethod.BULLET_PAYMENT, LocalDate.of(2027, 1, 31));

        assertThat(rows)
                .extracting(Installment::dueDate)
                .containsExactly(LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31), LocalDate.of(2027, 4, 30));
    }

    /** UC-018 BR-008: 予定表の元本の合計は、引き出した額に 1 円の差もなく等しい。最終回は元本を必ず含む。 */
    @Property
    void principal_sum_equals_the_drawdown_amount(
            @ForAll @LongRange(min = 1, max = 999_999_999_999_999L) long amount,
            @ForAll("rates") BigDecimal rate,
            @ForAll @IntRange(min = 1, max = 600) int termMonths,
            @ForAll RepaymentMethod method) {
        Assume.that(method == RepaymentMethod.BULLET_PAYMENT || amount >= termMonths);

        List<Installment> rows = RepaymentSchedule.build(amount, rate, termMonths, method, DRAWDOWN);

        assertThat(rows).hasSize(termMonths);
        assertThat(rows.stream().mapToLong(Installment::principal).sum()).isEqualTo(amount);
        assertThat(rows).allSatisfy(r -> {
            assertThat(r.principal()).isNotNegative();
            assertThat(r.interest()).isNotNegative();
        });
        assertThat(rows.get(termMonths - 1).principal()).isPositive();
    }

    /** UC-018 BR-007: 返済日は実行日から毎月の同じ日、その月にその日がなければ月末。 */
    @Property
    void due_dates_are_the_same_day_every_month_or_the_month_end(
            @ForAll("drawdownDates") LocalDate drawdownDate, @ForAll @IntRange(min = 1, max = 36) int termMonths) {
        List<Installment> rows =
                RepaymentSchedule.build(termMonths, BigDecimal.ONE, termMonths, RepaymentMethod.BULLET_PAYMENT, drawdownDate);

        for (int k = 1; k <= termMonths; k++) {
            LocalDate due = rows.get(k - 1).dueDate();
            LocalDate month = drawdownDate.withDayOfMonth(1).plusMonths(k);
            assertThat(due.withDayOfMonth(1)).isEqualTo(month);
            assertThat(due.getDayOfMonth()).isEqualTo(Math.min(drawdownDate.getDayOfMonth(), month.lengthOfMonth()));
        }
    }

    @Provide
    Arbitrary<BigDecimal> rates() {
        return Arbitraries.bigDecimals()
                .between(BigDecimal.ZERO, BigDecimal.valueOf(100))
                .ofScale(6);
    }

    @Provide
    Arbitrary<LocalDate> drawdownDates() {
        return Dates.dates().between(LocalDate.of(2026, 1, 1), LocalDate.of(2040, 12, 31));
    }
}
