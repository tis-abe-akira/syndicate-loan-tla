package com.example.syndicateloan.lending.domain;

import com.example.syndicateloan.shared.domain.OrganizationId;
import java.time.LocalDateTime;

/**
 * 回答の稟議(contribution_approval)。起案した依頼額の版への回答と拠出額を持つ。
 * applied は、この稟議の決裁で拠出の回答を確定させたか(承認、または否決による辞退の確定)。
 */
public record ContributionApproval(
        long id,
        OrganizationId lender,
        int requestRevision,
        ContributionAnswer answer,
        long amount,
        ContributionApprovalStatus status,
        boolean applied,
        LocalDateTime submittedAt,
        LocalDateTime decidedAt) {

    ContributionApproval decide(ContributionApprovalStatus next, boolean confirmsAnswer, LocalDateTime now) {
        if (!status.canMoveTo(next)) {
            throw new IllegalStateException("回答の稟議の遷移ではない: " + status + " -> " + next);
        }
        return new ContributionApproval(
                id, lender, requestRevision, answer, amount, next, confirmsAnswer, submittedAt, now);
    }
}
