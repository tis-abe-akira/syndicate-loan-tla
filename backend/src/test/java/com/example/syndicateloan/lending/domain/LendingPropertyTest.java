package com.example.syndicateloan.lending.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.shared.domain.ApprovalDecision;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.Result;
import com.example.syndicateloan.shared.domain.SharePie;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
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
 * spec/Drawdown.tla と spec/Repayment.tla の修正版(Drawdown_Fixed.cfg、Repayment_Fixed.cfg)の不変条件を、
 * ファシリティの貸出の集約で確かめる。
 *
 * <p>2 つの spec の Next(依頼、回答の稟議の起案と決裁、指定し直し、実行、取消、入金、遅延の判定、時間の経過)を
 * ランダムな順と引数で集約に送り、1 手ごとに性質を確かめる。各テストの名前は TLA+ の定義名と同じ。
 * 「先へ進める」という性質(…CanProceed、…CanBeAnswered、…IsPayable、Live_…)は、その操作を実際に集約に送って
 * 受け付けられることで確かめる。参加金融機関 2〜3 社、持分 1〜4 の小さな範囲で、TLC と同じく後ろ向きの経路を多く通す。
 */
class LendingPropertyTest {

    static final LocalDate START = LocalDate.of(2027, 1, 1);
    static final LocalDateTime NOW = LocalDateTime.of(2027, 1, 1, 9, 0);
    static final List<BigDecimal> RATES = List.of(BigDecimal.ZERO, new BigDecimal("1.5"), new BigDecimal("12"));

    /** 各参加金融機関のローンの持分は、ファシリティの持分を超えない(UC-016 BR-002, UC-018 BR-004) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_LoanWithinFacility(@ForAll("facilityShares") SharePie shares, @ForAll("runs") List<Step> steps) {
        run(shares, steps, (s, today) -> s.lenders()
                .forEach(l -> assertThat(s.loanShares().get(l)).isLessThanOrEqualTo(s.facilityShares().get(l))));
    }

    /** 確定した回答は、今の依頼額の版への回答である(UC-017 BR-005) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_ConfirmedIsCurrentRevision(@ForAll("facilityShares") SharePie shares, @ForAll("runs") List<Step> steps) {
        run(shares, steps, (s, today) -> s.requestedDrawdown().ifPresent(dd -> dd.contributions()
                .forEach((lender, c) -> {
                    if (!c.isPending()) {
                        // spec の confRev: 回答を確定させた稟議の版。アプリでは applied の稟議の行に残る
                        assertThat(dd.approvals())
                                .anyMatch(g -> g.lender().equals(lender)
                                        && g.applied()
                                        && g.requestRevision() == c.requestRevision());
                    }
                })));
    }

    /** 回答がそろったドローダウンには、取消のほかに先へ進む道がある: 実行できるか、依頼額を指定し直せる(F-3) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_AnsweredDrawdownCanProceed(@ForAll("facilityShares") SharePie shares, @ForAll("runs") List<Step> steps) {
        run(shares, steps, (s, today) -> s.requestedDrawdown()
                .filter(Drawdown::allAnswered)
                .ifPresent(dd -> {
                    Result<FacilityLending> forward = dd.confirmedContributions().total() == dd.terms().amount()
                            ? s.execute(ids(), dd.id(), dd.terms().drawdownDate(), NOW)
                            : s.respecify(dd.id(), fill(s, s.lenders().stream().toList(), dd.terms().amount()));
                    assertThat(forward).isInstanceOf(Result.Ok.class);
                }));
    }

    /** 未回答の参加金融機関は、まだ回答できるか、判断待ちの稟議を持つ(F-4) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_PendingCanBeAnswered(@ForAll("facilityShares") SharePie shares, @ForAll("runs") List<Step> steps) {
        run(shares, steps, (s, today) -> s.requestedDrawdown().ifPresent(dd -> dd.contributions()
                .forEach((lender, c) -> {
                    if (c.isPending()) {
                        boolean inReview = dd.currentApprovals(lender).stream()
                                .anyMatch(g -> g.status() == ContributionApprovalStatus.IN_REVIEW);
                        Result<FacilityLending> answer = s.draftAnswer(
                                ids(), dd.id(), lender, ContributionAnswer.DECLINED, 0, c.requestRevision(), NOW);
                        assertThat(inReview || answer instanceof Result.Ok).isTrue();
                    }
                })));
    }

    /** ローンのシェアパイの合計 = 未入金の行の元本の合計(EX-31、UC-018 BR-008) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_PieEqualsUnpaidPrincipal(@ForAll("facilityShares") SharePie shares, @ForAll("runs") List<Step> steps) {
        run(shares, steps, (s, today) -> assertThat(s.loanShares().total())
                .isEqualTo(unpaid(s).stream().mapToLong(ScheduleItem::principal).sum()));
    }

    /** 完済済みのローンに、未入金の行は残らない(brief BR-22、F-5) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_CompletedMeansSettled(@ForAll("facilityShares") SharePie shares, @ForAll("runs") List<Step> steps) {
        run(shares, steps, (s, today) -> {
            if (s.loan().map(l -> l.status() == LoanStatus.COMPLETED).orElse(false)) {
                assertThat(unpaid(s)).isEmpty();
            }
        });
    }

    /** 未入金の行は、いつか記録できる(F-5)。各ドローダウンの最も古い未入金の行が、返済日に記録できる */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Inv_EveryUnpaidRowIsPayable(@ForAll("facilityShares") SharePie shares, @ForAll("runs") List<Step> steps) {
        run(shares, steps, (s, today) -> {
            if (!unpaid(s).isEmpty()) {
                assertThat(s.loanShares().total()).isPositive();
            }
            for (Drawdown dd : s.drawdowns()) {
                dd.schedule().stream().filter(i -> !i.isPaid()).findFirst().ifPresent(first -> {
                    LocalDate day = first.dueDate().isAfter(today) ? first.dueDate() : today;
                    Result<FacilityLending> paid = s.recordPayment(
                            ids(), first.id(), day, first.principal() + first.interest(), day, NOW);
                    assertThat(paid).isInstanceOf(Result.Ok.class);
                });
            }
        });
    }

    /** 返済日を過ぎた未入金の行があれば、遅延として把握される(F-6)。弱い公平性の下で、遅延の判定がいつも効く */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void Live_OverdueIsDetected(@ForAll("facilityShares") SharePie shares, @ForAll("runs") List<Step> steps) {
        run(shares, steps, (s, today) -> {
            if (s.hasOverdue(today)) {
                FacilityLending checked = s.markOverdue(today).orElseThrow();
                assertThat(checked.loan().orElseThrow().status()).isEqualTo(LoanStatus.OVERDUE);
            }
        });
    }

    /** 入金の配分の合計は、行の元本・利息に 1 円の差もなく等しい(UC-019 の事後条件) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void RepaymentDistributionIsExact(@ForAll("facilityShares") SharePie shares, @ForAll("runs") List<Step> steps) {
        run(shares, steps, (s, today) -> s.drawdowns().stream()
                .flatMap(d -> d.schedule().stream())
                .forEach(i -> i.repayment().ifPresent(r -> {
                    assertThat(r.principalDistribution().total()).isEqualTo(i.principal());
                    assertThat(r.interestDistribution().total()).isEqualTo(i.interest());
                })));
    }

    /** 依頼中のドローダウンはファシリティに 1 つまで(UC-016 BR-007、DB の部分ユニーク索引と同じ) */
    @Property(edgeCases = EdgeCasesMode.NONE)
    void OneRequestedDrawdown(@ForAll("facilityShares") SharePie shares, @ForAll("runs") List<Step> steps) {
        run(shares, steps, (s, today) -> assertThat(s.drawdowns().stream()
                        .filter(d -> d.status() == DrawdownStatus.REQUESTED)
                        .count())
                .isLessThanOrEqualTo(1));
    }

    // ------------------------------------------------------------------ 実行

    record Step(Action action, int a, int b, int c, int d) {}

    enum Action {
        REQUEST,
        DRAFT_ANSWER,
        DECIDE,
        RESPECIFY,
        EXECUTE,
        CANCEL,
        RECORD_PAYMENT,
        MARK_OVERDUE,
        TICK
    }

    @Provide
    Arbitrary<SharePie> facilityShares() {
        return Arbitraries.longs().between(1, 4).list().ofMinSize(2).ofMaxSize(3).map(list -> {
            TreeMap<OrganizationId, Long> shares = new TreeMap<>();
            for (int i = 0; i < list.size(); i++) {
                shares.put(new OrganizationId(i + 1), list.get(i));
            }
            return new SharePie(shares);
        });
    }

    @Provide
    Arbitrary<List<Step>> runs() {
        // 取消は依頼を終わらせるので、まれにする(多いと実行・入金まで進む実行がなくなる)
        Arbitrary<Action> action = Arbitraries.frequency(
                Tuple.of(20, Action.REQUEST),
                Tuple.of(50, Action.DRAFT_ANSWER),
                Tuple.of(40, Action.DECIDE),
                Tuple.of(15, Action.RESPECIFY),
                Tuple.of(20, Action.EXECUTE),
                Tuple.of(1, Action.CANCEL),
                Tuple.of(30, Action.RECORD_PAYMENT),
                Tuple.of(10, Action.MARK_OVERDUE),
                Tuple.of(30, Action.TICK));
        Arbitrary<Integer> small = Arbitraries.integers().between(0, 5);
        return Combinators.combine(action, small, small, small, small)
                .as(Step::new)
                .list()
                .ofMinSize(60)
                .ofMaxSize(120);
    }

    private void run(SharePie shares, List<Step> steps, BiConsumer<FacilityLending, LocalDate> invariant) {
        IdGenerator ids = ids();
        FacilityLending s = new FacilityLending(
                1, 0, START, START.plusYears(2), shares, Optional.empty(), List.of());
        LocalDate today = START;
        for (Step step : steps) {
            if (step.action() == Action.TICK) {
                today = tick(s, today, step);
            } else {
                Result<FacilityLending> result = apply(s, step, ids, today);
                if (result instanceof Result.Ok<FacilityLending> ok) {
                    s = ok.value();
                }
                Statistics.label("action").collect(step.action(), result instanceof Result.Ok);
                if (result instanceof Result.Err<FacilityLending> err) {
                    Statistics.label("rejected").collect(step.action(), err.error().code());
                }
            }
            invariant.accept(s, today);
        }
        // 性質が空振りしていないこと: 実行と入金まで進み、完済や指定し直しも起きる
        boolean executed = s.drawdowns().stream().anyMatch(d -> d.status() == DrawdownStatus.EXECUTED);
        boolean paid = s.drawdowns().stream().flatMap(d -> d.schedule().stream()).anyMatch(ScheduleItem::isPaid);
        boolean respecified = s.drawdowns().stream()
                .flatMap(d -> d.contributions().values().stream())
                .anyMatch(c -> c.requestRevision() > 1);
        Statistics.label("executed").collect(executed);
        Statistics.label("executed").coverage(c -> c.check(true).percentage(p -> p >= 10));
        Statistics.label("paid").collect(paid);
        Statistics.label("paid").coverage(c -> c.check(true).percentage(p -> p >= 5));
        Statistics.label("respecified").collect(respecified);
        Statistics.label("respecified").coverage(c -> c.check(true).percentage(p -> p >= 5));
        boolean completed = s.loan().map(l -> l.status() == LoanStatus.COMPLETED).orElse(false);
        Statistics.label("completed").collect(completed);
        Statistics.label("completed").coverage(c -> c.check(true).percentage(p -> p >= 1));
    }

    private static Result<FacilityLending> apply(FacilityLending s, Step st, IdGenerator ids, LocalDate today) {
        List<OrganizationId> lenders = s.lenders().stream().toList();
        Optional<Drawdown> requested = s.requestedDrawdown();
        return switch (st.action()) {
            case REQUEST -> {
                long amount = 1 + st.a() % Math.max(1, s.facilityShares().total());
                int term = 1 + st.c() % 3;
                RepaymentMethod method = RepaymentMethod.values()[st.d() % 2];
                DrawdownTerms terms = new DrawdownTerms(
                        amount, RATES.get(st.d() % RATES.size()), today.plusDays(st.b() == 0 ? 1 : 0), term, method);
                Optional<SharePie> split =
                        switch (st.c() % 3) {
                            case 0 -> Optional.empty(); // 持分で按分(BR-006)
                            case 1 -> Optional.of(SharePie.of(fill(s, rotate(lenders, st.b()), amount))); // 余地の範囲で指定
                            default -> Optional.of(SharePie.of(Map.of(lenders.get(st.b() % lenders.size()), amount)));
                        };
                yield s.requestDrawdown(ids, terms, split, today);
            }
            case DRAFT_ANSWER -> {
                if (requested.isEmpty()) {
                    yield s.cancel(-1);
                }
                Drawdown dd = requested.get();
                // 回答できる参加金融機関を選ぶ(いなければ誰でも。拒まれる経路も通す)
                List<OrganizationId> open = lenders.stream().filter(dd::canDraft).toList();
                List<OrganizationId> pool = open.isEmpty() || st.c() == 5 ? lenders : open;
                OrganizationId lender = pool.get(st.a() % pool.size());
                Contribution c = dd.contributions().get(lender);
                // 応諾を多めにする(実行まで進む実行を増やす)。辞退・増額は F-3・F-4 の経路を通す
                ContributionAnswer answer = st.b() < 4
                        ? ContributionAnswer.ACCEPTED
                        : st.b() == 4 ? ContributionAnswer.DECLINED : ContributionAnswer.INCREASED;
                long amount =
                        switch (answer) {
                            case ACCEPTED -> c.requestedAmount();
                            case DECLINED -> 0;
                            default -> c.requestedAmount() + 1 + st.c() % 2;
                        };
                int seen = st.d() == 0 ? c.requestRevision() - 1 : c.requestRevision();
                yield s.draftAnswer(ids, dd.id(), lender, answer, amount, seen, NOW);
            }
            case DECIDE -> {
                List<ContributionApproval> inReview = s.drawdowns().stream()
                        .flatMap(d -> d.approvals().stream())
                        .filter(g -> g.status() == ContributionApprovalStatus.IN_REVIEW)
                        .toList();
                if (inReview.isEmpty()) {
                    yield s.decideContributionApproval(-1, ApprovalDecision.APPROVE, NOW);
                }
                ApprovalDecision decision = st.b() < 4
                        ? ApprovalDecision.APPROVE
                        : st.b() == 4 ? ApprovalDecision.REJECT : ApprovalDecision.REMAND;
                yield s.decideContributionApproval(inReview.get(st.a() % inReview.size()).id(), decision, NOW);
            }
            case RESPECIFY -> {
                if (requested.isEmpty()) {
                    yield s.respecify(-1, Map.of());
                }
                Drawdown dd = requested.get();
                List<OrganizationId> changed = new ArrayList<>();
                for (int i = 0; i < lenders.size(); i++) {
                    if (((st.a() + 1) >> i & 1) == 1) {
                        changed.add(lenders.get(i));
                    }
                }
                long kept = dd.confirmedContributions().amounts().entrySet().stream()
                        .filter(e -> !changed.contains(e.getKey()))
                        .mapToLong(Map.Entry::getValue)
                        .sum();
                long target = st.c() == 0 ? st.b() : Math.max(0, dd.terms().amount() - kept);
                yield s.respecify(dd.id(), fill(s, changed, target));
            }
            case EXECUTE -> s.execute(ids, requested.map(Drawdown::id).orElse(-1L), today, NOW);
            case CANCEL -> s.cancel(requested.map(Drawdown::id).orElse(-1L));
            case RECORD_PAYMENT -> {
                List<ScheduleItem> unpaid = unpaid(s);
                if (unpaid.isEmpty()) {
                    yield s.recordPayment(ids, -1, today, 0, today, NOW);
                }
                ScheduleItem item = unpaid.get(st.a() % unpaid.size());
                yield s.recordPayment(ids, item.id(), today, item.principal() + item.interest(), today, NOW);
            }
            case MARK_OVERDUE -> s.markOverdue(today);
            case TICK -> throw new IllegalStateException("TICK は run で扱う");
        };
    }

    /** 時間を進める。依頼中のドローダウンの実行日や、未入金の行の返済日(とその翌日)へ跳ぶ。 */
    private static LocalDate tick(FacilityLending s, LocalDate today, Step st) {
        Optional<LocalDate> nextDue = unpaid(s).stream()
                .map(ScheduleItem::dueDate)
                .filter(d -> !d.isBefore(today))
                .min(LocalDate::compareTo);
        Optional<LocalDate> executionDate = s.requestedDrawdown().map(d -> d.terms().drawdownDate());
        LocalDate target =
                switch (st.a()) {
                    case 0, 1 -> executionDate.or(() -> nextDue).orElse(today);
                    case 2, 3 -> nextDue.orElse(today);
                    case 4 -> nextDue.map(d -> d.plusDays(1)).orElse(today);
                    default -> today.plusDays(1);
                };
        // 依頼中のドローダウンの実行日は、6 回に 1 回だけ越える(越えると取り消すしかない、UC-018 A5)
        if (st.a() != 5 && executionDate.filter(d -> !d.isBefore(today) && d.isBefore(target)).isPresent()) {
            return executionDate.get();
        }
        return target.isAfter(today) ? target : today;
    }

    /** 参加金融機関の並びの順に、拠出の余地を埋めて total を配る(余地の合計を超える分は最後の参加金融機関に寄せる)。 */
    private static Map<OrganizationId, Long> fill(FacilityLending s, List<OrganizationId> order, long total) {
        Map<OrganizationId, Long> split = new HashMap<>();
        long left = total;
        for (OrganizationId l : order) {
            long take = Math.min(left, s.room(l));
            split.put(l, take);
            left -= take;
        }
        if (left > 0 && !order.isEmpty()) {
            split.merge(order.get(order.size() - 1), left, Long::sum);
        }
        return split;
    }

    private static List<OrganizationId> rotate(List<OrganizationId> list, int by) {
        List<OrganizationId> rotated = new ArrayList<>(list);
        java.util.Collections.rotate(rotated, by);
        return rotated;
    }

    private static List<ScheduleItem> unpaid(FacilityLending s) {
        return s.drawdowns().stream()
                .flatMap(d -> d.schedule().stream())
                .filter(i -> !i.isPaid())
                .toList();
    }

    private static IdGenerator ids() {
        AtomicLong counter = new AtomicLong(100);
        return counter::incrementAndGet;
    }
}
