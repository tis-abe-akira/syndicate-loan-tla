package com.example.syndicateloan.lending.domain;

/** 回答の稟議の状態(Drawdown.tla の ringis の st)。 */
public enum ContributionApprovalStatus {
    IN_REVIEW,
    APPROVED,
    REJECTED,
    REMANDED;

    public boolean canMoveTo(ContributionApprovalStatus next) {
        return this == IN_REVIEW && next != IN_REVIEW;
    }
}
