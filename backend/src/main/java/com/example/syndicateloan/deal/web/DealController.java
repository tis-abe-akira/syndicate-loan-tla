package com.example.syndicateloan.deal.web;

import com.example.syndicateloan.deal.application.DealService;
import com.example.syndicateloan.deal.domain.Deal;
import com.example.syndicateloan.deal.domain.DealStatus;
import com.example.syndicateloan.deal.domain.FacilityStatus;
import com.example.syndicateloan.deal.domain.FormationApprovalStatus;
import com.example.syndicateloan.deal.domain.ParticipantRole;
import com.example.syndicateloan.deal.domain.ParticipationStatus;
import com.example.syndicateloan.organization.application.OrganizationService;
import com.example.syndicateloan.shared.domain.ApprovalDecision;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.SharePie;
import com.example.syndicateloan.shared.web.ShareView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 融資案件と組成(Formation.tla)の API。操作の応答は、操作の後の融資案件の全体。 */
@RestController
@RequestMapping("/api/deals")
public class DealController {

    // ------------------------------------------------------------------ 要求

    public record CreateDealRequest(
            @NotNull Long borrowerOrganizationId,
            @NotNull Long leadOrganizationId,
            @NotBlank @Size(max = 2000) String purpose,
            @NotNull @Pattern(regexp = "[A-Z]{3}") String currency) {}

    public record InviteRequest(@NotNull Long organizationId) {}

    /** 参加の回答。応諾なら応諾額(1 以上)、見送りなら応諾額は 0 か省略。 */
    public record AnswerRequest(@NotNull ParticipationStatus answer, @PositiveOrZero Long commitmentAmount) {}

    public record ShareRequest(@NotNull Long organizationId, @NotNull @PositiveOrZero Long amount) {}

    /** ファシリティの組成・修正。持分はリード銀行の分も含む。 */
    public record FormFacilityRequest(
            @NotNull LocalDate startDate, @NotNull LocalDate endDate, @NotEmpty List<@Valid ShareRequest> shares) {}

    public record DecisionRequest(@NotNull ApprovalDecision decision) {}

    // ------------------------------------------------------------------ 応答

    public record DealView(
            long id,
            long borrowerOrganizationId,
            String borrowerName,
            long leadOrganizationId,
            String leadName,
            String purpose,
            String currency,
            DealStatus status,
            int version,
            List<ParticipantView> participants,
            FacilityView facility,
            List<FormationApprovalView> approvals) {}

    public record ParticipantView(
            long organizationId,
            String organizationName,
            ParticipantRole role,
            ParticipationStatus status,
            Long commitmentAmount) {}

    public record FacilityView(
            long id,
            LocalDate startDate,
            LocalDate endDate,
            FacilityStatus status,
            long commitmentAmount,
            List<ShareView> shares) {}

    public record FormationApprovalView(
            long id, FormationApprovalStatus status, LocalDateTime submittedAt, LocalDateTime decidedAt) {}

    private final DealService deals;
    private final OrganizationService organizations;

    public DealController(DealService deals, OrganizationService organizations) {
        this.deals = deals;
        this.organizations = organizations;
    }

    @PostMapping
    public ResponseEntity<DealView> create(@Valid @RequestBody CreateDealRequest request) {
        Deal deal = deals.create(
                new OrganizationId(request.borrowerOrganizationId()),
                new OrganizationId(request.leadOrganizationId()),
                request.purpose(),
                request.currency());
        return ResponseEntity.created(URI.create("/api/deals/" + deal.id())).body(view(deal));
    }

    @GetMapping
    public List<DealView> list() {
        return deals.list().stream().map(this::view).toList();
    }

    @GetMapping("/{dealId}")
    public DealView get(@PathVariable long dealId) {
        return view(deals.get(dealId));
    }

    @PostMapping("/{dealId}/participants")
    public DealView invite(@PathVariable long dealId, @Valid @RequestBody InviteRequest request) {
        return view(deals.invite(dealId, new OrganizationId(request.organizationId())));
    }

    @PutMapping("/{dealId}/participants/{organizationId}/answer")
    public DealView answer(
            @PathVariable long dealId, @PathVariable long organizationId, @Valid @RequestBody AnswerRequest request) {
        long amount = request.commitmentAmount() == null ? 0 : request.commitmentAmount();
        return view(deals.answerParticipation(dealId, new OrganizationId(organizationId), request.answer(), amount));
    }

    @PutMapping("/{dealId}/facility")
    public DealView formOrEdit(@PathVariable long dealId, @Valid @RequestBody FormFacilityRequest request) {
        Map<OrganizationId, Long> shares = new HashMap<>();
        request.shares().forEach(s -> shares.merge(new OrganizationId(s.organizationId()), s.amount(), Long::sum));
        return view(deals.formOrEdit(dealId, request.startDate(), request.endDate(), SharePie.of(shares)));
    }

    @PostMapping("/{dealId}/formation-approvals")
    public DealView submitForApproval(@PathVariable long dealId) {
        return view(deals.submitForApproval(dealId));
    }

    @PostMapping("/{dealId}/formation-approvals/{approvalId}/decision")
    public DealView decide(
            @PathVariable long dealId, @PathVariable long approvalId, @Valid @RequestBody DecisionRequest request) {
        return view(deals.decideApproval(dealId, approvalId, request.decision()));
    }

    @PostMapping("/{dealId}/withdrawal")
    public DealView withdraw(@PathVariable long dealId) {
        return view(deals.withdraw(dealId));
    }

    @PostMapping("/{dealId}/declination")
    public DealView decline(@PathVariable long dealId) {
        return view(deals.decline(dealId));
    }

    private DealView view(Deal deal) {
        Set<Long> ids = new HashSet<>();
        ids.add(deal.borrower().value());
        deal.participants().keySet().forEach(org -> ids.add(org.value()));
        Map<Long, String> names = organizations.names(ids);
        return new DealView(
                deal.id(),
                deal.borrower().value(),
                names.get(deal.borrower().value()),
                deal.lead().value(),
                names.get(deal.lead().value()),
                deal.purpose(),
                deal.currency(),
                deal.status(),
                deal.version(),
                deal.participants().values().stream()
                        .map(p -> new ParticipantView(
                                p.organizationId().value(),
                                names.get(p.organizationId().value()),
                                p.role(),
                                p.status(),
                                p.commitmentAmount() == 0 ? null : p.commitmentAmount()))
                        .toList(),
                deal.facility()
                        .map(f -> new FacilityView(
                                f.id(),
                                f.startDate(),
                                f.endDate(),
                                f.status(),
                                f.commitment(),
                                ShareView.listOf(f.shares(), names)))
                        .orElse(null),
                deal.approvals().stream()
                        .map(a -> new FormationApprovalView(a.id(), a.status(), a.submittedAt(), a.decidedAt()))
                        .toList());
    }
}
