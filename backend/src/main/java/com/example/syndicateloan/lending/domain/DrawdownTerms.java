package com.example.syndicateloan.lending.domain;

import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_DRAWDOWN_TERMS;

import com.example.syndicateloan.shared.domain.DomainError;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/** ドローダウンの条件: 引き出す額、年利(%)、実行日、返済期間(月)、返済方法(UC-016 step 3〜6)。 */
public record DrawdownTerms(
        long amount, BigDecimal annualInterestRate, LocalDate drawdownDate, int termMonths, RepaymentMethod method) {

    /** 入力の範囲(UC-016 A5、BR-008)。年利は小数 6 桁まで(NUMERIC(9,6))。 */
    Optional<DomainError> validate() {
        if (amount < 1) {
            return error("引き出す額は 1 円以上");
        }
        if (termMonths < 1 || termMonths > 600) {
            return error("返済期間は 1〜600 か月");
        }
        if (annualInterestRate.signum() < 0
                || annualInterestRate.compareTo(BigDecimal.valueOf(100)) > 0
                || annualInterestRate.stripTrailingZeros().scale() > 6) {
            return error("年利は 0〜100%、小数 6 桁まで");
        }
        if (method == RepaymentMethod.EQUAL_INSTALLMENT && amount < termMonths) {
            // Repayment.tla と同じく、各回の元本が 0 になる極小額は扱わない
            return error("元利均等返済では、引き出す額を返済期間(月数)以上にする");
        }
        return Optional.empty();
    }

    private static Optional<DomainError> error(String detail) {
        return Optional.of(new DomainError(INVALID_DRAWDOWN_TERMS, detail));
    }
}
