package com.example.syndicateloan.lending.domain;

/**
 * 参加金融機関ごとの拠出(drawdown_contribution)。依頼額、依頼額の版(UC-017 BR-005)、回答、確定した拠出額。
 * 未回答なら確定した拠出額は 0(DB では NULL、Drawdown.tla の contrib)。
 */
public record Contribution(long requestedAmount, int requestRevision, ContributionAnswer answer, long answeredAmount) {

    public Contribution {
        if (requestedAmount < 0 || requestRevision < 1) {
            throw new IllegalArgumentException("依頼額は 0 以上、版は 1 以上: " + requestedAmount + ", " + requestRevision);
        }
        if (answer == ContributionAnswer.PENDING ? answeredAmount != 0 : !answer.fits(requestedAmount, answeredAmount)) {
            throw new IllegalArgumentException("回答と拠出額が合わない: " + answer + " " + answeredAmount);
        }
    }

    static Contribution pending(long requestedAmount, int requestRevision) {
        return new Contribution(requestedAmount, requestRevision, ContributionAnswer.PENDING, 0);
    }

    public boolean isPending() {
        return answer == ContributionAnswer.PENDING;
    }

    Contribution confirm(ContributionAnswer confirmed, long amount) {
        return new Contribution(requestedAmount, requestRevision, confirmed, amount);
    }
}
