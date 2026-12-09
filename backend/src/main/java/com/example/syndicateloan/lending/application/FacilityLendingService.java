package com.example.syndicateloan.lending.application;

import static com.example.syndicateloan.shared.domain.ErrorCode.FACILITY_NOT_FOUND;

import com.example.syndicateloan.lending.domain.ContributionAnswer;
import com.example.syndicateloan.lending.domain.DrawdownTerms;
import com.example.syndicateloan.lending.domain.FacilityLending;
import com.example.syndicateloan.lending.persistence.FacilityLendingRepository;
import com.example.syndicateloan.shared.application.BusinessClock;
import com.example.syndicateloan.shared.domain.ApprovalDecision;
import com.example.syndicateloan.shared.domain.DomainException;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.Result;
import com.example.syndicateloan.shared.domain.SharePie;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ファシリティの貸出(ドローダウンと返済)の操作。集約を読み、業務の「今日」と日時を添えて操作を送り、読んだときの
 * version で書く(別の操作が先に書いていれば 409)。業務の判定は集約がする。
 */
@Service
public class FacilityLendingService {

    private final FacilityLendingRepository facilities;
    private final IdGenerator ids;
    private final BusinessClock clock;

    public FacilityLendingService(FacilityLendingRepository facilities, IdGenerator ids, BusinessClock clock) {
        this.facilities = facilities;
        this.ids = ids;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public FacilityLending get(long facilityId) {
        return facilities.find(facilityId)
                .orElseThrow(() -> new DomainException(FACILITY_NOT_FOUND, "FIXED のファシリティ " + facilityId + " がない"));
    }

    @Transactional(readOnly = true)
    public List<FacilityLending> list() {
        return facilities.findFixedIds().stream().map(this::get).toList();
    }

    @Transactional(readOnly = true)
    public long dealIdOf(long facilityId) {
        return facilities.dealIdOf(facilityId).orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<Long> facilityIdsWithLoan() {
        return facilities.findIdsWithLoan();
    }

    @Transactional
    public FacilityLending requestDrawdown(long facilityId, DrawdownTerms terms, Optional<SharePie> requested) {
        return apply(facilityId, s -> s.requestDrawdown(ids, terms, requested, clock.today()));
    }

    @Transactional
    public FacilityLending draftAnswer(
            long facilityId,
            long drawdownId,
            OrganizationId lender,
            ContributionAnswer answer,
            long amount,
            int seenRevision) {
        return apply(
                facilityId, s -> s.draftAnswer(ids, drawdownId, lender, answer, amount, seenRevision, clock.now()));
    }

    @Transactional
    public FacilityLending decideApproval(long facilityId, long approvalId, ApprovalDecision decision) {
        return apply(facilityId, s -> s.decideContributionApproval(approvalId, decision, clock.now()));
    }

    @Transactional
    public FacilityLending respecify(long facilityId, long drawdownId, Map<OrganizationId, Long> changes) {
        return apply(facilityId, s -> s.respecify(drawdownId, changes));
    }

    @Transactional
    public FacilityLending execute(long facilityId, long drawdownId) {
        return apply(facilityId, s -> s.execute(ids, drawdownId, clock.today(), clock.now()));
    }

    @Transactional
    public FacilityLending cancel(long facilityId, long drawdownId) {
        return apply(facilityId, s -> s.cancel(drawdownId));
    }

    @Transactional
    public FacilityLending recordPayment(long facilityId, long scheduleItemId, LocalDate receivedOn, long amount) {
        return apply(
                facilityId,
                s -> s.recordPayment(ids, scheduleItemId, receivedOn, amount, clock.today(), clock.now()));
    }

    /** 遅延の判定(FR-017、FixOverdue)。遅延にするものがなければ何も書かない(日次の処理から何度呼んでもよい)。 */
    @Transactional
    public FacilityLending markOverdue(long facilityId) {
        return apply(facilityId, s -> s.markOverdue(clock.today()));
    }

    private FacilityLending apply(long facilityId, Function<FacilityLending, Result<FacilityLending>> command) {
        FacilityLending before = get(facilityId);
        FacilityLending after = command.apply(before).orElseThrow();
        if (after.equals(before)) {
            return before;
        }
        facilities.update(before, after);
        return get(facilityId);
    }
}
