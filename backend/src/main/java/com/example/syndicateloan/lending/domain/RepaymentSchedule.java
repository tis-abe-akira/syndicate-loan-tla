package com.example.syndicateloan.lending.domain;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 返済予定表の計算(UC-018 BR-005〜BR-008)。銀行営業日への調整(C-005)と祝日は扱わない。
 *
 * <p>月利は年利 ÷ 12。年利は小数 6 桁まで(NUMERIC(9,6))なので、月利 = A ÷ D(A = 年利 × 10^6、D = 100 × 12 × 10^6)
 * と整数の比で表し、支払額・利息を丸めの誤差なく求める。
 */
public final class RepaymentSchedule {

    /** 月利の分母: 年利(%)を 10^6 倍した整数 A に対して、月利 = A / D。 */
    private static final BigInteger D = BigInteger.valueOf(1_200_000_000L);

    public record Installment(int installmentNo, LocalDate dueDate, long principal, long interest) {}

    private RepaymentSchedule() {}

    public static List<Installment> build(
            long amount, BigDecimal annualRatePercent, int termMonths, RepaymentMethod method, LocalDate drawdownDate) {
        BigInteger a = annualRatePercent.movePointRight(6).toBigIntegerExact();
        List<Installment> rows = new ArrayList<>(termMonths);
        long remaining = amount;
        long payment = method == RepaymentMethod.EQUAL_INSTALLMENT ? payment(amount, a, termMonths) : 0;
        for (int k = 1; k <= termMonths; k++) {
            // バレット返済は最終回まで元本が減らないので、どちらも「直前の元本の残り × 月利」になる
            long interest = interest(remaining, a);
            long principal;
            if (k == termMonths) {
                principal = remaining; // BR-005・BR-006: 最終回は元本の残りの全額
            } else if (method == RepaymentMethod.BULLET_PAYMENT) {
                principal = 0;
            } else {
                // 支払額の切り上げが積み重なって元本の残りを食い尽くさないよう、最終回に 1 円以上を残す。
                // 最終回が元本を必ず含むことが、入金の順(FixPayInOrder)で完済 ⇒ 全行入金済みが成り立つ前提になる。
                principal = Math.max(0, Math.min(payment - interest, remaining - 1));
            }
            rows.add(new Installment(k, drawdownDate.plusMonths(k), principal, interest));
            remaining -= principal;
        }
        return rows;
    }

    /**
     * 元利均等返済の毎回の支払額(BR-005): 元本 × 月利 × (1 + 月利)^n ÷ ((1 + 月利)^n − 1) の 1 円未満を切り上げ。
     * 年利 0% なら元本 ÷ n の切り上げ。月利 = A / D を代入すると P·A·(D+A)^n ÷ (D·((D+A)^n − D^n)) になる。
     */
    static long payment(long amount, BigInteger a, int n) {
        BigInteger p = BigInteger.valueOf(amount);
        if (a.signum() == 0) {
            return ceilDiv(p, BigInteger.valueOf(n));
        }
        BigInteger growth = D.add(a).pow(n);
        BigInteger numerator = p.multiply(a).multiply(growth);
        BigInteger denominator = D.multiply(growth.subtract(D.pow(n)));
        return ceilDiv(numerator, denominator);
    }

    /** 利息: 元本(の残り)× 月利 の 1 円未満を切り捨て(BR-005・BR-006)。 */
    static long interest(long principal, BigInteger a) {
        return BigInteger.valueOf(principal).multiply(a).divide(D).longValueExact();
    }

    private static long ceilDiv(BigInteger numerator, BigInteger denominator) {
        BigInteger[] qr = numerator.divideAndRemainder(denominator);
        return qr[0].add(qr[1].signum() > 0 ? BigInteger.ONE : BigInteger.ZERO).longValueExact();
    }
}
