package com.example.syndicateloan.deal.domain;

import java.time.LocalDateTime;

/** 組成の稟議(formation_approval)。判断待ちなら decidedAt は null。 */
public record FormationApproval(
        long id, FormationApprovalStatus status, LocalDateTime submittedAt, LocalDateTime decidedAt) {

    FormationApproval decide(FormationApprovalStatus next, LocalDateTime now) {
        if (!status.canMoveTo(next)) {
            throw new IllegalStateException("組成の稟議の遷移ではない: " + status + " -> " + next);
        }
        return new FormationApproval(id, next, submittedAt, now);
    }
}
