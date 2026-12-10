package com.example.syndicateloan.shared.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.LongRange;
import org.junit.jupiter.api.Test;

/** 按分(UC-016 BR-005、最大剰余方式)。数値例は ddd-syndicate-loan の brief/05 EX-01〜EX-06。 */
class SharePieProrationTest {

    static final OrganizationId A = new OrganizationId(1);
    static final OrganizationId B = new OrganizationId(2);
    static final OrganizationId C = new OrganizationId(3);

    @Test
    void EX01_divides_exactly_when_there_is_no_fraction() {
        SharePie pie = pie(50_000_000, 30_000_000, 20_000_000);

        assertThat(pie.prorate(50_000_000)).isEqualTo(pie(25_000_000, 15_000_000, 10_000_000));
    }

    @Test
    void EX02_gives_the_remaining_yen_to_the_largest_fraction() {
        SharePie pie = pie(50_000_000, 30_000_000, 20_000_000);

        assertThat(pie.prorate(10_000_001)).isEqualTo(pie(5_000_001, 3_000_000, 2_000_000));
    }

    @Test
    void EX03_breaks_ties_of_fraction_and_share_by_registration_order() {
        assertThat(pie(1, 1, 1).prorate(100)).isEqualTo(pie(34, 33, 33));
    }

    @Test
    void EX04_prorates_over_the_loan_pie() {
        SharePie loan = pie(49_000_000, 15_000_000, 16_000_000);

        assertThat(loan.prorate(1_000_001)).isEqualTo(pie(612_501, 187_500, 200_000));
    }

    @Test
    void breaks_ties_of_fraction_by_the_larger_share_before_registration_order() {
        // 正確な値は A 0.5、B 1.5。小数部は同じなので、持分の大きい B に 1 円を配る(A の方が登録は古い)
        SharePie pie = SharePie.of(Map.of(A, 1L, B, 3L));

        assertThat(pie.prorate(2)).isEqualTo(SharePie.of(Map.of(A, 0L, B, 2L)));
    }

    @Test
    void EX06_cannot_prorate_over_an_empty_pie() {
        assertThatThrownBy(() -> pie(0, 0, 0).prorate(1)).isInstanceOf(IllegalStateException.class);
    }

    @Property
    void EX05_sum_is_exact_and_each_value_is_within_floor_and_ceiling(
            @ForAll("pies") SharePie pie, @ForAll @LongRange(min = 0, max = 999_999_999_999_999L) long amount) {
        SharePie distribution = pie.prorate(amount);

        assertThat(distribution.members()).isEqualTo(pie.members());
        assertThat(distribution.total()).isEqualTo(amount);
        BigInteger total = BigInteger.valueOf(pie.total());
        pie.amounts().forEach((org, share) -> {
            BigInteger exactTimesTotal = BigInteger.valueOf(amount).multiply(BigInteger.valueOf(share));
            BigInteger valueTimesTotal = BigInteger.valueOf(distribution.get(org)).multiply(total);
            // 切り捨て以上・切り上げ以下 ⇔ |値 × 合計 − 額 × 持分| < 合計
            assertThat(valueTimesTotal.subtract(exactTimesTotal).abs()).isLessThan(total);
        });
    }

    @Provide
    Arbitrary<SharePie> pies() {
        Arbitrary<Long> share = Arbitraries.oneOf(
                Arbitraries.longs().between(0, 5), Arbitraries.longs().between(0, 166_666_666_666_666L));
        return share.list()
                .ofMinSize(1)
                .ofMaxSize(6)
                .filter(shares -> shares.stream().mapToLong(Long::longValue).sum() > 0)
                .map(SharePieProrationTest::pieOf);
    }

    private static SharePie pie(long a, long b, long c) {
        return pieOf(List.of(a, b, c));
    }

    private static SharePie pieOf(List<Long> shares) {
        TreeMap<OrganizationId, Long> amounts = new TreeMap<>();
        for (int i = 0; i < shares.size(); i++) {
            amounts.put(new OrganizationId(i + 1), shares.get(i));
        }
        return new SharePie(amounts);
    }
}
