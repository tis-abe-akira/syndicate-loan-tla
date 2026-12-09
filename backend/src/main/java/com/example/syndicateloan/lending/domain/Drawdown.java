package com.example.syndicateloan.lending.domain;

import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.SharePie;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * ドローダウン(drawdown)と、その拠出・回答の稟議・返済予定表。ドローダウンは上書きせず、履歴として行を残す。
 * 実行していなければ executedAt は null で、返済予定表は空。
 */
public record Drawdown(
        long id,
        DrawdownTerms terms,
        DrawdownStatus status,
        LocalDateTime executedAt,
        SortedMap<OrganizationId, Contribution> contributions,
        List<ContributionApproval> approvals,
        List<ScheduleItem> schedule) {

    public Drawdown {
        contributions = Collections.unmodifiableSortedMap(new TreeMap<>(contributions));
        approvals = List.copyOf(approvals);
        schedule = List.copyOf(schedule);
    }

    /** すべての参加金融機関の回答が確定した(Drawdown.tla の AllAnswered)。 */
    public boolean allAnswered() {
        return contributions.values().stream().noneMatch(Contribution::isPending);
    }

    /** 確定した拠出額(Drawdown.tla の contrib)。未回答は 0。 */
    public SharePie confirmedContributions() {
        SortedMap<OrganizationId, Long> confirmed = new TreeMap<>();
        contributions.forEach((lender, c) -> confirmed.put(lender, c.answeredAmount()));
        return new SharePie(confirmed);
    }

    /** 今の依頼額の版への回答の稟議(Drawdown.tla の CurrentRingis)。 */
    public List<ContributionApproval> currentApprovals(OrganizationId lender) {
        int revision = contributions.get(lender).requestRevision();
        return approvals.stream()
                .filter(g -> g.lender().equals(lender) && g.requestRevision() == revision)
                .toList();
    }

    /**
     * 回答の稟議を起案できる(Drawdown.tla の CanDraft、FixRejectedAnswer)。依頼中で、回答が未確定で、今の版への稟議が
     * どれも差し戻し済み(差し戻しは再申請できる)。
     */
    public boolean canDraft(OrganizationId lender) {
        return status == DrawdownStatus.REQUESTED
                && contributions.get(lender).isPending()
                && currentApprovals(lender).stream().allMatch(g -> g.status() == ContributionApprovalStatus.REMANDED);
    }

    Drawdown with(
            DrawdownStatus nextStatus,
            LocalDateTime nextExecutedAt,
            SortedMap<OrganizationId, Contribution> nextContributions,
            List<ContributionApproval> nextApprovals,
            List<ScheduleItem> nextSchedule) {
        if (nextStatus != status && !status.canMoveTo(nextStatus)) {
            throw new IllegalStateException("ドローダウンの遷移ではない: " + status + " -> " + nextStatus);
        }
        return new Drawdown(id, terms, nextStatus, nextExecutedAt, nextContributions, nextApprovals, nextSchedule);
    }
}
