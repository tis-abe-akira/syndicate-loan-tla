package com.example.syndicateloan.deal.domain;

/** 組成の稟議の状態(Formation.tla の ringi)。VOID は謝絶か、組成中でない融資案件への承認で無効にしたもの。 */
public enum FormationApprovalStatus {
    IN_REVIEW,
    APPROVED,
    REJECTED,
    REMANDED,
    VOID;

    public boolean canMoveTo(FormationApprovalStatus next) {
        return this == IN_REVIEW && next != IN_REVIEW;
    }
}
