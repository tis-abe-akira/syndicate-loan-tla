package com.example.syndicateloan.deal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.shared.domain.ApprovalDecision;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.Result;
import com.example.syndicateloan.shared.domain.SharePie;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.EdgeCasesMode;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tuple;
import net.jqwik.api.statistics.Statistics;

/**
 * spec/Formation.tla の修正版(Formation_Fixed.cfg)の不変条件・性質を、融資案件の集約で確かめる。
 *
 * <p>Next のアクション(参加の回答、組成・修正、起案、決裁、取下げ、謝絶)をランダムな順と引数で並べて集約に送り、
 * 1 手ごとに、前後の集約について性質を確かめる。拒まれた操作は集約を変えない。各テストの名前は TLA+ の定義名と同じ。
 * 出資者 3 社、応諾額 0〜3、リード銀行の持分 0〜2 の小さな範囲で、TLC と同じく後ろ向きの経路を多く通す。
 */
class FormationPropertyTest {

    static final OrganizationId BORROWER = new OrganizationId(1);
    static final OrganizationId LEAD = new OrganizationId(2);
    static final List<OrganizationId> INVESTORS =
            List.of(new OrganizationId(11), new OrganizationId(12), new OrganizationId(13));
    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 9, 0);

    /** FIXED のファシリティは組成済みの融資案件にだけある(BR-006, BR-010) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_FixedOnlyWhenFormed(@ForAll("runs") List<Step> steps) {
        run(steps, (before, after) -> {
            if (isFixed(after)) {
                assertThat(after.status()).isEqualTo(DealStatus.FORMED);
            }
        });
    }

    /** FIXED のファシリティの持分は、今の参加の回答(応諾額)で裏付けられている(F-1) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_FixedSharesBacked(@ForAll("runs") List<Step> steps) {
        run(steps, (before, after) -> {
            if (isFixed(after)) {
                after.facility().orElseThrow().shares().amounts().forEach((org, share) -> {
                    if (INVESTORS.contains(org)) {
                        Participant p = after.participants().get(org);
                        assertThat(p.status()).isEqualTo(ParticipationStatus.ACCEPTED);
                        assertThat(share).isLessThanOrEqualTo(p.commitmentAmount());
                    }
                });
            }
        });
    }

    /** 取下げ・謝絶の融資案件に、ファシリティも進行中の組成の稟議も残らない(F-2) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_TerminatedDealIsClean(@ForAll("runs") List<Step> steps) {
        run(steps, (before, after) -> {
            if (after.status() == DealStatus.WITHDRAWN || after.status() == DealStatus.DECLINED) {
                assertThat(after.facility()).isEmpty();
                assertThat(after.approvals()).noneMatch(a -> a.status() == FormationApprovalStatus.IN_REVIEW);
            }
        });
    }

    /** FIXED のファシリティのコミットメント額は 0 より大きい */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_FixedHasCommitment(@ForAll("runs") List<Step> steps) {
        run(steps, (before, after) -> {
            if (isFixed(after)) {
                assertThat(after.facility().orElseThrow().shares().total()).isPositive();
            }
        });
    }

    /** FIXED のファシリティの持分は変わらない(BR-006) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Prop_FixedIsFrozen(@ForAll("runs") List<Step> steps) {
        run(steps, (before, after) -> {
            if (isFixed(before)) {
                assertThat(isFixed(after)).isTrue();
                assertThat(after.facility()).isEqualTo(before.facility());
            }
        });
    }

    /** 取下げ・謝絶は終わりの状態で、元に戻らない */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Prop_TerminalIsSticky(@ForAll("runs") List<Step> steps) {
        run(steps, (before, after) -> {
            if (before.status() == DealStatus.WITHDRAWN || before.status() == DealStatus.DECLINED) {
                assertThat(after.status()).isEqualTo(before.status());
            }
        });
    }

    /** 判断待ちの組成の稟議は融資案件ごとに 1 つまで(DB の部分ユニーク索引と同じ) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void OneFormationApprovalInReview(@ForAll("runs") List<Step> steps) {
        run(steps, (before, after) -> assertThat(after.approvals().stream()
                        .filter(a -> a.status() == FormationApprovalStatus.IN_REVIEW)
                        .count())
                .isLessThanOrEqualTo(1));
    }

    // ------------------------------------------------------------------ 実行

    /** 1 手。action が操作を選び、a〜d がその引数を選ぶ。 */
    record Step(Action action, int a, int b, int c, int d) {}

    enum Action {
        INVITE,
        ANSWER,
        FORM_OR_EDIT,
        SUBMIT,
        DECIDE,
        WITHDRAW,
        DECLINE
    }

    @Provide
    Arbitrary<List<Step>> runs() {
        // 取下げ・謝絶は終わりの状態なので、まれにする(多いと組成済みまで進む実行がなくなる)。
        // 端の値(edge case)を混ぜると列挙の最後の DECLINE が頻繁に出るので、各性質は edgeCases = NONE で動かす
        Arbitrary<Action> action = Arbitraries.frequency(
                Tuple.of(2, Action.INVITE),
                Tuple.of(16, Action.ANSWER),
                Tuple.of(12, Action.FORM_OR_EDIT),
                Tuple.of(10, Action.SUBMIT),
                Tuple.of(12, Action.DECIDE),
                Tuple.of(1, Action.WITHDRAW),
                Tuple.of(1, Action.DECLINE));
        Arbitrary<Integer> small = Arbitraries.integers().between(0, 3);
        return Combinators.combine(action, small, small, small, small)
                .as(Step::new)
                .list()
                .ofMinSize(1)
                .ofMaxSize(40);
    }

    private void run(List<Step> steps, BiConsumer<Deal, Deal> property) {
        AtomicLong counter = new AtomicLong(1000);
        IdGenerator ids = counter::incrementAndGet;
        Deal deal = Deal.create(ids, BORROWER, LEAD, "運転資金", "JPY").orElseThrow();
        deal = deal.invite(INVESTORS.get(0)).orElseThrow().invite(INVESTORS.get(1)).orElseThrow();
        for (Step step : steps) {
            Deal before = deal;
            Result<Deal> result = apply(before, step, ids);
            if (result instanceof Result.Ok<Deal> ok) {
                deal = ok.value();
            }
            Statistics.label("action").collect(step.action(), result instanceof Result.Ok<Deal>);
            property.accept(before, deal);
        }
        // 性質が空振りしていないこと: 組成済みまで進む実行が十分ある
        Statistics.label("reached FORMED").collect(deal.status() == DealStatus.FORMED);
        Statistics.label("reached FORMED").coverage(c -> c.check(true).percentage(p -> p >= 5));
    }

    private static Result<Deal> apply(Deal deal, Step s, IdGenerator ids) {
        return switch (s.action()) {
            case INVITE -> deal.invite(INVESTORS.get(s.a() % INVESTORS.size()));
            case ANSWER -> deal.answerParticipation(
                    INVESTORS.get(s.a() % INVESTORS.size()),
                    s.b() == 0 ? ParticipationStatus.DECLINED : ParticipationStatus.ACCEPTED,
                    s.b() == 0 && s.c() < 3 ? 0 : s.c());
            case FORM_OR_EDIT -> deal.formOrEdit(
                    ids, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31), shares(deal, s));
            case SUBMIT -> deal.submitForApproval(ids, NOW);
            case DECIDE -> deal.approvals().isEmpty()
                    ? deal.decideApproval(-1, ApprovalDecision.APPROVE, NOW)
                    : deal.decideApproval(
                            deal.approvals().get(deal.approvals().size() - 1).id(),
                            s.a() < 2 ? ApprovalDecision.APPROVE : ApprovalDecision.values()[s.a() - 1],
                            NOW);
            case WITHDRAW -> deal.withdraw();
            case DECLINE -> deal.decline(NOW);
        };
    }

    /**
     * 組成の持分。4 回に 3 回は今の応諾額の範囲で決め(組成済みまで進む実行を増やす)、残りは応諾額を見ずに決める
     * (応諾していない出資者・参加者でない組織・応諾額の超過を拒むことを通す)。
     */
    private static SharePie shares(Deal deal, Step s) {
        Map<OrganizationId, Long> shares = new java.util.HashMap<>();
        shares.put(LEAD, (long) (s.d() % 2));
        for (int i = 0; i < INVESTORS.size(); i++) {
            OrganizationId investor = INVESTORS.get(i);
            Participant p = deal.participants().get(investor);
            long offer = p == null ? 0 : p.commitmentAmount();
            long share = s.c() == 0 ? (s.a() + i) % 3 : (offer == 0 ? 0 : 1 + (s.a() + s.b() + i) % offer);
            shares.put(investor, share);
        }
        return SharePie.of(shares);
    }

    private static boolean isFixed(Deal deal) {
        return deal.facility().map(f -> f.status() == FacilityStatus.FIXED).orElse(false);
    }
}
