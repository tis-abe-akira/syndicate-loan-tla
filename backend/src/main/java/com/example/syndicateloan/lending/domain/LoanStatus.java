package com.example.syndicateloan.lending.domain;

/** ローンの状態(Repayment.tla の loanStatus、brief BR-22 に FixOverdue と UC-018 BR-009 を足したもの)。 */
public enum LoanStatus {
    DRAFT,
    ACTIVE,
    OVERDUE,
    COMPLETED;

    public boolean canMoveTo(LoanStatus next) {
        return switch (this) {
            // 初回の入金(ACTIVE か、元本を払い切れば COMPLETED)、初回の入金前の延滞(FixOverdue、F-6)
            case DRAFT -> next == ACTIVE || next == OVERDUE || next == COMPLETED;
            case ACTIVE -> next == OVERDUE || next == COMPLETED;
            case OVERDUE -> next == ACTIVE || next == COMPLETED;
            // 完済したローンへの実行で返済中に戻る(UC-018 BR-009)
            case COMPLETED -> next == ACTIVE;
        };
    }
}
