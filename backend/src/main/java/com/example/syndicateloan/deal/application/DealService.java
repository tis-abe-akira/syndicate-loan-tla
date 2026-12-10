package com.example.syndicateloan.deal.application;

import static com.example.syndicateloan.shared.domain.ErrorCode.DEAL_NOT_FOUND;

import com.example.syndicateloan.deal.domain.Deal;
import com.example.syndicateloan.deal.domain.ParticipationStatus;
import com.example.syndicateloan.deal.persistence.DealRepository;
import com.example.syndicateloan.organization.application.OrganizationService;
import com.example.syndicateloan.organization.domain.OrganizationKind;
import com.example.syndicateloan.shared.application.BusinessClock;
import com.example.syndicateloan.shared.domain.ApprovalDecision;
import com.example.syndicateloan.shared.domain.DomainException;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.Result;
import com.example.syndicateloan.shared.domain.SharePie;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 融資案件の操作。集約を読み、操作を送り、読んだときの version で書く(別の操作が先に書いていれば 409)。
 * 業務の判定は集約がし、ここは組織の存在と種類の確認と、トランザクションの境界だけを持つ。
 */
@Service
public class DealService {

    private final DealRepository deals;
    private final OrganizationService organizations;
    private final IdGenerator ids;
    private final BusinessClock clock;

    public DealService(
            DealRepository deals, OrganizationService organizations, IdGenerator ids, BusinessClock clock) {
        this.deals = deals;
        this.organizations = organizations;
        this.ids = ids;
        this.clock = clock;
    }

    @Transactional
    public Deal create(OrganizationId borrower, OrganizationId lead, String purpose, String currency) {
        organizations.require(borrower, OrganizationKind.BORROWER);
        organizations.require(lead, OrganizationKind.FINANCIAL_INSTITUTION);
        Deal deal = Deal.create(ids, borrower, lead, purpose, currency).orElseThrow();
        deals.insert(deal);
        return get(deal.id());
    }

    @Transactional(readOnly = true)
    public Deal get(long dealId) {
        return deals.find(dealId)
                .orElseThrow(() -> new DomainException(DEAL_NOT_FOUND, "融資案件 " + dealId + " がない"));
    }

    @Transactional(readOnly = true)
    public List<Deal> list() {
        return deals.findAllIds().stream().map(this::get).toList();
    }

    @Transactional
    public Deal invite(long dealId, OrganizationId investor) {
        organizations.require(investor, OrganizationKind.FINANCIAL_INSTITUTION);
        return apply(dealId, deal -> deal.invite(investor));
    }

    @Transactional
    public Deal answerParticipation(
            long dealId, OrganizationId investor, ParticipationStatus answer, long commitmentAmount) {
        return apply(dealId, deal -> deal.answerParticipation(investor, answer, commitmentAmount));
    }

    @Transactional
    public Deal formOrEdit(long dealId, LocalDate startDate, LocalDate endDate, SharePie shares) {
        return apply(dealId, deal -> deal.formOrEdit(ids, startDate, endDate, shares));
    }

    @Transactional
    public Deal submitForApproval(long dealId) {
        return apply(dealId, deal -> deal.submitForApproval(ids, clock.now()));
    }

    @Transactional
    public Deal decideApproval(long dealId, long approvalId, ApprovalDecision decision) {
        return apply(dealId, deal -> deal.decideApproval(approvalId, decision, clock.now()));
    }

    @Transactional
    public Deal withdraw(long dealId) {
        return apply(dealId, Deal::withdraw);
    }

    @Transactional
    public Deal decline(long dealId) {
        return apply(dealId, deal -> deal.decline(clock.now()));
    }

    private Deal apply(long dealId, Function<Deal, Result<Deal>> command) {
        Deal before = get(dealId);
        Deal after = command.apply(before).orElseThrow();
        deals.update(before, after);
        return get(dealId);
    }
}
