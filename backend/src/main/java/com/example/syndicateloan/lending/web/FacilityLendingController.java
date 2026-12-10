package com.example.syndicateloan.lending.web;

import com.example.syndicateloan.lending.application.FacilityLendingService;
import com.example.syndicateloan.lending.domain.Contribution;
import com.example.syndicateloan.lending.domain.ContributionAnswer;
import com.example.syndicateloan.lending.domain.ContributionApproval;
import com.example.syndicateloan.lending.domain.ContributionApprovalStatus;
import com.example.syndicateloan.lending.domain.Drawdown;
import com.example.syndicateloan.lending.domain.DrawdownStatus;
import com.example.syndicateloan.lending.domain.DrawdownTerms;
import com.example.syndicateloan.lending.domain.FacilityLending;
import com.example.syndicateloan.lending.domain.LoanStatus;
import com.example.syndicateloan.lending.domain.RepaymentMethod;
import com.example.syndicateloan.lending.domain.ScheduleItem;
import com.example.syndicateloan.organization.application.OrganizationService;
import com.example.syndicateloan.shared.application.BusinessClock;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.SharePie;
import com.example.syndicateloan.shared.web.DecisionRequest;
import com.example.syndicateloan.shared.web.ShareView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * FIXED のファシリティの貸出(Drawdown.tla・Repayment.tla)の API。操作の応答は、操作の後のファシリティの貸出の全体。
 */
@RestController
@RequestMapping("/api/facilities")
public class FacilityLendingController {

    // ------------------------------------------------------------------ 要求

    public record AmountRequest(@NotNull Long organizationId, @NotNull @PositiveOrZero Long amount) {}

    /** ドローダウンの依頼。requested を省くと、引き出す額をファシリティの持分で按分した依頼額になる。 */
    public record RequestDrawdownRequest(
            @NotNull Long amount,
            @NotNull @Digits(integer = 3, fraction = 6) BigDecimal annualInterestRate,
            @NotNull LocalDate drawdownDate,
            @NotNull Integer termMonths,
            @NotNull RepaymentMethod repaymentMethod,
            List<@Valid AmountRequest> requested) {}

    /** 拠出の回答の稟議の起案。requestRevision は回答した依頼の版(画面で見ていた版)。 */
    public record DraftAnswerRequest(
            @NotNull ContributionAnswer answer, @NotNull @PositiveOrZero Long amount, @NotNull Integer requestRevision) {}

    /** 依頼額の指定し直し。指定し直す参加金融機関の新しい依頼額だけを送る。 */
    public record RespecifyRequest(@NotEmpty List<@Valid AmountRequest> changes) {}

    public record PaymentRequest(@NotNull LocalDate receivedOn, @NotNull Long amount) {}

    // ------------------------------------------------------------------ 応答

    public record FacilityLendingView(
            long facilityId,
            long dealId,
            int version,
            LocalDate startDate,
            LocalDate endDate,
            LocalDate today,
            long commitmentAmount,
            long availableAmount,
            List<ShareView> facilityShares,
            @Nullable LoanView loan,
            List<DrawdownView> drawdowns) {}

    public record LoanView(long id, LoanStatus status, long outstandingPrincipal, List<ShareView> shares) {}

    public record DrawdownView(
            long id,
            long amount,
            BigDecimal annualInterestRate,
            LocalDate drawdownDate,
            int termMonths,
            RepaymentMethod repaymentMethod,
            DrawdownStatus status,
            @Nullable LocalDateTime executedAt,
            long confirmedTotal,
            List<ContributionView> contributions,
            List<ContributionApprovalView> approvals,
            List<ScheduleItemView> schedule) {}

    public record ContributionView(
            long organizationId,
            String organizationName,
            long requestedAmount,
            int requestRevision,
            ContributionAnswer answer,
            @Nullable Long answeredAmount,
            boolean canDraft) {}

    public record ContributionApprovalView(
            long id,
            long organizationId,
            String organizationName,
            int requestRevision,
            ContributionAnswer answer,
            long amount,
            ContributionApprovalStatus status,
            boolean applied,
            LocalDateTime submittedAt,
            @Nullable LocalDateTime decidedAt) {}

    public record ScheduleItemView(
            long id,
            int installmentNo,
            LocalDate dueDate,
            long principal,
            long interest,
            boolean paid,
            boolean overdue,
            @Nullable LocalDate receivedOn,
            List<DistributionView> distributions) {}

    public record DistributionView(long organizationId, String organizationName, long principal, long interest) {}

    private final FacilityLendingService lending;
    private final OrganizationService organizations;
    private final BusinessClock clock;

    public FacilityLendingController(
            FacilityLendingService lending, OrganizationService organizations, BusinessClock clock) {
        this.lending = lending;
        this.organizations = organizations;
        this.clock = clock;
    }

    @GetMapping
    public List<FacilityLendingView> list() {
        return lending.list().stream().map(this::view).toList();
    }

    @GetMapping("/{facilityId}")
    public FacilityLendingView get(@PathVariable long facilityId) {
        return view(lending.get(facilityId));
    }

    @PostMapping("/{facilityId}/drawdowns")
    public FacilityLendingView request(
            @PathVariable long facilityId, @Valid @RequestBody RequestDrawdownRequest request) {
        DrawdownTerms terms = new DrawdownTerms(
                request.amount(),
                request.annualInterestRate(),
                request.drawdownDate(),
                request.termMonths(),
                request.repaymentMethod());
        Optional<SharePie> requested =
                Optional.ofNullable(request.requested()).map(list -> SharePie.of(amounts(list)));
        return view(lending.requestDrawdown(facilityId, terms, requested));
    }

    @PostMapping("/{facilityId}/drawdowns/{drawdownId}/contributions/{organizationId}/approvals")
    public FacilityLendingView draftAnswer(
            @PathVariable long facilityId,
            @PathVariable long drawdownId,
            @PathVariable long organizationId,
            @Valid @RequestBody DraftAnswerRequest request) {
        return view(lending.draftAnswer(
                facilityId,
                drawdownId,
                new OrganizationId(organizationId),
                request.answer(),
                request.amount(),
                request.requestRevision()));
    }

    @PostMapping("/{facilityId}/contribution-approvals/{approvalId}/decision")
    public FacilityLendingView decide(
            @PathVariable long facilityId, @PathVariable long approvalId, @Valid @RequestBody DecisionRequest request) {
        return view(lending.decideApproval(facilityId, approvalId, request.decision()));
    }

    @PutMapping("/{facilityId}/drawdowns/{drawdownId}/requested-amounts")
    public FacilityLendingView respecify(
            @PathVariable long facilityId, @PathVariable long drawdownId, @Valid @RequestBody RespecifyRequest request) {
        return view(lending.respecify(facilityId, drawdownId, amounts(request.changes())));
    }

    @PostMapping("/{facilityId}/drawdowns/{drawdownId}/execution")
    public FacilityLendingView execute(@PathVariable long facilityId, @PathVariable long drawdownId) {
        return view(lending.execute(facilityId, drawdownId));
    }

    @PostMapping("/{facilityId}/drawdowns/{drawdownId}/cancellation")
    public FacilityLendingView cancel(@PathVariable long facilityId, @PathVariable long drawdownId) {
        return view(lending.cancel(facilityId, drawdownId));
    }

    @PostMapping("/{facilityId}/schedule-items/{scheduleItemId}/repayment")
    public FacilityLendingView recordPayment(
            @PathVariable long facilityId,
            @PathVariable long scheduleItemId,
            @Valid @RequestBody PaymentRequest request) {
        return view(lending.recordPayment(facilityId, scheduleItemId, request.receivedOn(), request.amount()));
    }

    /** 遅延の判定を今すぐ動かす(日次の処理と同じ)。 */
    @PostMapping("/{facilityId}/overdue-check")
    public FacilityLendingView markOverdue(@PathVariable long facilityId) {
        return view(lending.markOverdue(facilityId));
    }

    private static Map<OrganizationId, Long> amounts(List<AmountRequest> list) {
        Map<OrganizationId, Long> amounts = new HashMap<>();
        list.forEach(a -> amounts.merge(new OrganizationId(a.organizationId()), a.amount(), Long::sum));
        return amounts;
    }

    private FacilityLendingView view(FacilityLending s) {
        Set<Long> ids = new HashSet<>();
        s.lenders().forEach(org -> ids.add(org.value()));
        Map<Long, String> names = organizations.names(ids);
        LocalDate today = clock.today();
        return new FacilityLendingView(
                s.facilityId(),
                lending.dealIdOf(s.facilityId()),
                s.version(),
                s.startDate(),
                s.endDate(),
                today,
                s.facilityShares().total(),
                s.available(),
                ShareView.listOf(s.facilityShares(), names),
                s.loan()
                        .map(loan -> new LoanView(
                                loan.id(), loan.status(), loan.shares().total(), ShareView.listOf(loan.shares(), names)))
                        .orElse(null),
                s.drawdowns().stream().map(d -> view(d, names, today)).toList());
    }

    private static DrawdownView view(Drawdown d, Map<Long, String> names, LocalDate today) {
        DrawdownTerms t = d.terms();
        return new DrawdownView(
                d.id(),
                t.amount(),
                t.annualInterestRate(),
                t.drawdownDate(),
                t.termMonths(),
                t.method(),
                d.status(),
                d.executedAt(),
                d.confirmedContributions().total(),
                d.contributions().entrySet().stream()
                        .map(e -> contribution(e.getKey(), e.getValue(), d, names))
                        .toList(),
                d.approvals().stream().map(g -> approval(g, names)).toList(),
                d.schedule().stream().map(item -> item(item, names, today)).toList());
    }

    private static ContributionView contribution(
            OrganizationId lender, Contribution c, Drawdown d, Map<Long, String> names) {
        return new ContributionView(
                lender.value(),
                names.get(lender.value()),
                c.requestedAmount(),
                c.requestRevision(),
                c.answer(),
                c.isPending() ? null : c.answeredAmount(),
                d.canDraft(lender));
    }

    private static ContributionApprovalView approval(ContributionApproval g, Map<Long, String> names) {
        return new ContributionApprovalView(
                g.id(),
                g.lender().value(),
                names.get(g.lender().value()),
                g.requestRevision(),
                g.answer(),
                g.amount(),
                g.status(),
                g.applied(),
                g.submittedAt(),
                g.decidedAt());
    }

    private static ScheduleItemView item(ScheduleItem item, Map<Long, String> names, LocalDate today) {
        return new ScheduleItemView(
                item.id(),
                item.installmentNo(),
                item.dueDate(),
                item.principal(),
                item.interest(),
                item.isPaid(),
                item.isOverdue(today),
                item.repayment().map(r -> r.receivedOn()).orElse(null),
                item.repayment()
                        .map(r -> r.principalDistribution().members().stream()
                                .map(org -> new DistributionView(
                                        org.value(),
                                        names.get(org.value()),
                                        r.principalDistribution().get(org),
                                        r.interestDistribution().get(org)))
                                .toList())
                        .orElse(List.of()));
    }
}
