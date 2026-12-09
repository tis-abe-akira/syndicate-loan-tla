package com.example.syndicateloan;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.support.Api;
import com.example.syndicateloan.support.ApiTest;
import com.example.syndicateloan.support.FormationSteps;
import com.example.syndicateloan.support.MutableClock;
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
@ApiTest
class TlcCounterexampleApiTest {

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
        deal.decide(approval, "APPROVE").rejected(409, "APPROVAL_NOT_IN_REVIEW");

        Api.Response view = deal.view().expect(200);
        assertThat(view.<String>read("$.status")).isEqualTo("DECLINED");
        assertThat(view.<Object>read("$.facility")).isNull();
        assertThat(view.<String>read("$.approvals[0].status")).isEqualTo("VOID");
    }
}
