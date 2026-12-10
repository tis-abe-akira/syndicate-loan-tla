package com.example.syndicateloan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.syndicateloan.deal.domain.Deal;
import com.example.syndicateloan.deal.domain.DealStatus;
import com.example.syndicateloan.deal.persistence.DealRepository;
import com.example.syndicateloan.lending.domain.DrawdownTerms;
import com.example.syndicateloan.lending.domain.FacilityLending;
import com.example.syndicateloan.lending.domain.RepaymentMethod;
import com.example.syndicateloan.lending.persistence.FacilityLendingRepository;
import com.example.syndicateloan.shared.application.MutableClock;
import com.example.syndicateloan.shared.domain.DomainException;
import com.example.syndicateloan.shared.domain.ErrorCode;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.support.Api;
import com.example.syndicateloan.support.IntegrationTest;
import com.example.syndicateloan.support.FormationSteps;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * 楽観的排他制御(BR-30)。同じ版を読んだ 2 つの操作のうち、後から書く方は何も書かずに CONCURRENT_UPDATE(409)で
 * 拒まれる。集約の中の判定(依頼中のドローダウンは 1 つ、など)は、並んだ操作でも崩れない。
 */
@IntegrationTest
class OptimisticLockTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    MutableClock clock;

    @Autowired
    DealRepository deals;

    @Autowired
    FacilityLendingRepository facilities;

    @Autowired
    IdGenerator ids;

    Api api;

    @BeforeEach
    void setUp() {
        api = new Api(mvc);
        clock.setToday(LocalDate.of(2026, 12, 1));
    }

    @Test
    void second_writer_of_the_same_deal_version_is_rejected() {
        long dealId = new FormationSteps(api).dealId;
        Deal first = deals.find(dealId).orElseThrow();
        Deal second = deals.find(dealId).orElseThrow();

        deals.update(first, first.withdraw().orElseThrow());

        assertThatThrownBy(() -> deals.update(second, second.decline(LocalDateTime.now()).orElseThrow()))
                .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.error().code())
                        .isEqualTo(ErrorCode.CONCURRENT_UPDATE));
        Deal stored = deals.find(dealId).orElseThrow();
        assertThat(stored.status()).isEqualTo(DealStatus.WITHDRAWN);
        assertThat(stored.version()).isEqualTo(first.version() + 1);
    }

    @Test
    void two_drawdowns_requested_from_the_same_facility_version_leave_only_one() {
        long facilityId = new FormationSteps(api).fix(2, 2, 0);
        FacilityLending first = facilities.find(facilityId).orElseThrow();
        FacilityLending second = facilities.find(facilityId).orElseThrow();
        DrawdownTerms terms = new DrawdownTerms(
                2, BigDecimal.ONE, LocalDate.of(2026, 12, 1), 1, RepaymentMethod.BULLET_PAYMENT);
        LocalDate today = clock.today();

        facilities.update(first, first.requestDrawdown(ids, terms, Optional.empty(), today).orElseThrow());

        assertThatThrownBy(() -> facilities.update(
                        second, second.requestDrawdown(ids, terms, Optional.empty(), today).orElseThrow()))
                .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.error().code())
                        .isEqualTo(ErrorCode.CONCURRENT_UPDATE));
        assertThat(facilities.find(facilityId).orElseThrow().drawdowns()).hasSize(1);
    }
}
