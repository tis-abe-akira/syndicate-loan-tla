package com.example.syndicateloan.deal.domain;

import static com.example.syndicateloan.shared.domain.ErrorCode.ALREADY_PARTICIPATING;
import static com.example.syndicateloan.shared.domain.ErrorCode.APPROVAL_NOT_FOUND;
import static com.example.syndicateloan.shared.domain.ErrorCode.APPROVAL_NOT_IN_REVIEW;
import static com.example.syndicateloan.shared.domain.ErrorCode.FORMATION_APPROVAL_VOIDED;
import static com.example.syndicateloan.shared.domain.ErrorCode.DEAL_NOT_PREPARING;
import static com.example.syndicateloan.shared.domain.ErrorCode.EMPTY_COMMITMENT;
import static com.example.syndicateloan.shared.domain.ErrorCode.FACILITY_NOT_DRAFTED;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_COMMITMENT;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_DEAL;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_FACILITY_PERIOD;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_TRANSITION;
import static com.example.syndicateloan.shared.domain.ErrorCode.NO_ACCEPTED_INVESTOR;
import static com.example.syndicateloan.shared.domain.ErrorCode.PARTICIPANT_NOT_FOUND;
import static com.example.syndicateloan.shared.domain.ErrorCode.PARTICIPATION_LOCKED;
import static com.example.syndicateloan.shared.domain.ErrorCode.SHARES_NOT_BACKED;
import static com.example.syndicateloan.shared.domain.ErrorCode.SHARE_HOLDER_NOT_PARTICIPANT;

import com.example.syndicateloan.shared.domain.ApprovalDecision;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.Result;
import com.example.syndicateloan.shared.domain.SharePie;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * 融資案件の集約(根は deal、排他は deal.version)。参加者、組成中・組成済みのファシリティと持分、組成の稟議を持つ。
 *
 * <p>操作は spec/Formation.tla のアクションに 1 対 1 で対応し、修正案(FixParticipationLock、FixApprovalGuard)を入れた
 * ガードで判定する。操作は新しい集約を返すか、拒んだ理由を返す。この型は不変で、version は永続化の層が進める。
 */
public record Deal(
        long id,
        OrganizationId borrower,
        OrganizationId lead,
        String purpose,
        String currency,
        DealStatus status,
        int version,
        SortedMap<OrganizationId, Participant> participants,
        Optional<Facility> facility,
        List<FormationApproval> approvals) {

    public Deal {
        participants = Collections.unmodifiableSortedMap(new TreeMap<>(participants));
        approvals = List.copyOf(approvals);
    }

    /** 融資案件を作る。リード銀行は参加者(LEAD_ARRANGER、ACCEPTED)として最初から入る。 */
    public static Result<Deal> create(
            IdGenerator ids, OrganizationId borrower, OrganizationId lead, String purpose, String currency) {
        if (borrower.equals(lead)) {
            return Result.err(INVALID_DEAL, "借り手とリード銀行は別の組織にする");
        }
        return Result.ok(new Deal(
                ids.next(),
                borrower,
                lead,
                purpose,
                currency,
                DealStatus.PREPARING,
                0,
                new TreeMap<>(Map.of(lead, Participant.lead(lead))),
                Optional.empty(),
                List.of()));
    }

    /** 出資者を招く。Formation.tla では出資者の集合は定数なので、組成準備中だけ足せる。 */
    public Result<Deal> invite(OrganizationId org) {
        if (!status.isOpenForChanges()) {
            return Result.err(DEAL_NOT_PREPARING, "出資者を招けるのは組成準備中だけ(今は " + status + ")");
        }
        if (participants.containsKey(org)) {
            return Result.err(ALREADY_PARTICIPATING, "組織 " + org + " はすでに参加者");
        }
        return Result.ok(withParticipant(Participant.invited(org)));
    }

    /**
     * 出資者が参加を回答する(AnswerParticipation、FR-020)。応諾なら応諾額は 1 以上、見送りなら 0。
     * 回答を変えられるのは組成準備中だけ(FixParticipationLock、F-1)。
     */
    public Result<Deal> answerParticipation(OrganizationId org, ParticipationStatus answer, long commitmentAmount) {
        if (!status.isOpenForChanges()) {
            return Result.err(PARTICIPATION_LOCKED, "組成の稟議を起案した後は参加の回答を変えられない(今は " + status + ")");
        }
        Participant participant = participants.get(org);
        if (participant == null || participant.role() != ParticipantRole.INVESTOR) {
            return Result.err(PARTICIPANT_NOT_FOUND, "組織 " + org + " はこの融資案件の出資者ではない");
        }
        boolean valid =
                switch (answer) {
                    case ACCEPTED -> commitmentAmount >= 1;
                    case DECLINED -> commitmentAmount == 0;
                    case INVITED -> false;
                };
        if (!valid) {
            return Result.err(INVALID_COMMITMENT, "応諾なら応諾額は 1 以上、見送りなら 0: " + answer + " " + commitmentAmount);
        }
        return Result.ok(withParticipant(new Participant(org, ParticipantRole.INVESTOR, answer, commitmentAmount)));
    }

    /**
     * リード銀行がファシリティを組成する、または組成中のものを直す(FormOrEdit、UC-015)。
     * 持分は参加者ごとの額で、リード銀行の分も含む。0 の持分は持たない。
     */
    public Result<Deal> formOrEdit(IdGenerator ids, LocalDate startDate, LocalDate endDate, SharePie shares) {
        // 組成準備中なら、ファシリティは NONE か DRAFT で、組成の稟議は判断待ちでない(起案で FORMING になるため)
        if (!status.isOpenForChanges()) {
            return Result.err(DEAL_NOT_PREPARING, "ファシリティを組成・修正できるのは組成準備中だけ(今は " + status + ")");
        }
        if (!endDate.isAfter(startDate)) {
            return Result.err(INVALID_FACILITY_PERIOD, "引き出せる期間の終わりは始まりより後にする");
        }
        SharePie positive = shares.withoutZeros();
        Optional<OrganizationId> outsider = positive.members().stream()
                .filter(org -> !participants.containsKey(org))
                .findFirst();
        if (outsider.isPresent()) {
            return Result.err(SHARE_HOLDER_NOT_PARTICIPANT, "組織 " + outsider.get() + " はこの融資案件の参加者ではない");
        }
        boolean anyAccepted = participants.values().stream()
                .anyMatch(p -> p.role() == ParticipantRole.INVESTOR && p.status() == ParticipationStatus.ACCEPTED);
        if (!anyAccepted) {
            return Result.err(NO_ACCEPTED_INVESTOR, "応諾した出資者がいない(UC-015 A1)");
        }
        if (!sharesBacked(positive)) {
            return Result.err(SHARES_NOT_BACKED, "出資者の持分が応諾額を超えるか、応諾していない(UC-015 A5)");
        }
        if (positive.total() == 0) {
            return Result.err(EMPTY_COMMITMENT, "コミットメント額(持分の合計)が 0");
        }
        long facilityId = facility.map(Facility::id).orElseGet(ids::next);
        Facility drafted = new Facility(facilityId, startDate, endDate, FacilityStatus.DRAFT, positive);
        return Result.ok(with(status, Optional.of(drafted), approvals, participants));
    }

    /**
     * 組成の稟議を起案する(SubmitRingi、UC-015 step 7)。融資案件は組成中になる。
     * 起案の時点の応諾額で持分を検証し直す(FixParticipationLock、F-1)。
     */
    public Result<Deal> submitForApproval(IdGenerator ids, LocalDateTime now) {
        if (!status.canMoveTo(DealStatus.FORMING)) {
            return Result.err(INVALID_TRANSITION, "組成の稟議を起案できるのは組成準備中だけ(今は " + status + ")");
        }
        if (facility.isEmpty()) {
            return Result.err(FACILITY_NOT_DRAFTED, "組成中のファシリティがない");
        }
        if (!sharesBacked(facility.get().shares())) {
            return Result.err(SHARES_NOT_BACKED, "持分が今の応諾額で裏付けられない。ファシリティを直してから起案する");
        }
        List<FormationApproval> next = new ArrayList<>(approvals);
        next.add(new FormationApproval(ids.next(), FormationApprovalStatus.IN_REVIEW, now, null));
        return Result.ok(with(DealStatus.FORMING, facility, next, participants));
    }

    /**
     * 組成の稟議の最終決裁を受ける(ApproveRingi / RejectOrRemandRingi)。
     * 承認でファシリティは FIXED、融資案件は組成済みになる。ただし融資案件が組成中でなければ、稟議を無効にするだけ
     * (FixApprovalGuard、F-2)。否決・差し戻しで融資案件は組成準備中に戻る(BR-010)。
     */
    public Result<Deal> decideApproval(long approvalId, ApprovalDecision decision, LocalDateTime now) {
        Optional<FormationApproval> found =
                approvals.stream().filter(a -> a.id() == approvalId).findFirst();
        if (found.isEmpty()) {
            return Result.err(APPROVAL_NOT_FOUND, "組成の稟議 " + approvalId + " はこの融資案件にない");
        }
        FormationApproval approval = found.get();
        if (approval.status() == FormationApprovalStatus.VOID) {
            return Result.err(FORMATION_APPROVAL_VOIDED, "組成の稟議 " + approvalId + " は謝絶で無効になっている");
        }
        if (approval.status() != FormationApprovalStatus.IN_REVIEW) {
            return Result.err(APPROVAL_NOT_IN_REVIEW, "組成の稟議 " + approvalId + " は判断待ちでない(" + approval.status() + ")");
        }
        return Result.ok(switch (decision) {
            case APPROVE -> {
                if (status != DealStatus.FORMING) {
                    yield with(status, facility, replace(approval.decide(FormationApprovalStatus.VOID, now)), participants);
                }
                Facility fixed = facility.map(f -> new Facility(
                                f.id(), f.startDate(), f.endDate(), FacilityStatus.FIXED, f.shares()))
                        .orElseThrow();
                yield with(
                        DealStatus.FORMED,
                        Optional.of(fixed),
                        replace(approval.decide(FormationApprovalStatus.APPROVED, now)),
                        participants);
            }
            case REJECT, REMAND -> {
                FormationApprovalStatus outcome = decision == ApprovalDecision.REJECT
                        ? FormationApprovalStatus.REJECTED
                        : FormationApprovalStatus.REMANDED;
                DealStatus back = status == DealStatus.FORMING ? DealStatus.PREPARING : status;
                yield with(back, facility, replace(approval.decide(outcome, now)), participants);
            }
        });
    }

    /** 借り手が申し込みを取り下げる(Withdraw、FR-041)。組成準備中だけ。ファシリティは破棄する(BR-010)。 */
    public Result<Deal> withdraw() {
        if (!status.canMoveTo(DealStatus.WITHDRAWN)) {
            return Result.err(INVALID_TRANSITION, "取り下げられるのは組成準備中だけ(今は " + status + ")");
        }
        return Result.ok(with(DealStatus.WITHDRAWN, Optional.empty(), approvals, participants));
    }

    /**
     * リード銀行が融資案件を謝絶する(Decline、FR-040)。組成済みでなければできる。
     * ファシリティは破棄し、判断待ちの組成の稟議は無効にする(FixApprovalGuard、F-2)。
     */
    public Result<Deal> decline(LocalDateTime now) {
        if (!status.canMoveTo(DealStatus.DECLINED)) {
            return Result.err(INVALID_TRANSITION, "謝絶できるのは組成済みでない融資案件だけ(今は " + status + ")");
        }
        List<FormationApproval> voided = approvals.stream()
                .map(a -> a.status() == FormationApprovalStatus.IN_REVIEW
                        ? a.decide(FormationApprovalStatus.VOID, now)
                        : a)
                .toList();
        return Result.ok(with(DealStatus.DECLINED, Optional.empty(), voided, participants));
    }

    /** 持分が今の参加の回答(応諾額)で裏付けられているか(Formation.tla の SharesBacked)。 */
    public boolean sharesBacked(SharePie shares) {
        return shares.amounts().entrySet().stream().allMatch(e -> {
            Participant p = participants.get(e.getKey());
            return p != null && p.backs(e.getValue());
        });
    }

    private Deal withParticipant(Participant participant) {
        SortedMap<OrganizationId, Participant> next = new TreeMap<>(participants);
        next.put(participant.organizationId(), participant);
        return with(status, facility, approvals, next);
    }

    private List<FormationApproval> replace(FormationApproval decided) {
        return approvals.stream().map(a -> a.id() == decided.id() ? decided : a).toList();
    }

    private Deal with(
            DealStatus nextStatus,
            Optional<Facility> nextFacility,
            List<FormationApproval> nextApprovals,
            SortedMap<OrganizationId, Participant> nextParticipants) {
        if (nextStatus != status && !status.canMoveTo(nextStatus)) {
            throw new IllegalStateException("融資案件の遷移ではない: " + status + " -> " + nextStatus);
        }
        return new Deal(
                id, borrower, lead, purpose, currency, nextStatus, version, nextParticipants, nextFacility, nextApprovals);
    }
}
