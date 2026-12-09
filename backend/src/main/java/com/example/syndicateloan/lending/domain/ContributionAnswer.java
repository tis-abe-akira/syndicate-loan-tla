package com.example.syndicateloan.lending.domain;

/** 拠出の回答(Drawdown.tla の answer)。PENDING は未回答。 */
public enum ContributionAnswer {
    PENDING,
    ACCEPTED,
    DECLINED,
    INCREASED;

    /** 回答と拠出額の組が合うか(UC-017 BR-001): 応諾は依頼額、辞退は 0、増額は依頼額より大きい。 */
    public boolean fits(long requestedAmount, long amount) {
        return switch (this) {
            case PENDING -> false;
            case ACCEPTED -> amount == requestedAmount;
            case DECLINED -> amount == 0;
            case INCREASED -> amount > requestedAmount;
        };
    }
}
