package com.example.syndicateloan.shared.domain;

import java.math.BigInteger;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * 参加金融機関ごとの金額(円)の組。ファシリティ・ローンの持分、拠出、按分の結果に使う(ADR-001: 金額で持つ Share Pie)。
 * 金額は 0 以上。0 の要素も持つ(ローンの持分は、引き出していない参加金融機関も 0 で持つ)。
 */
public record SharePie(SortedMap<OrganizationId, Long> amounts) {

    public SharePie {
        amounts.forEach((org, amount) -> {
            if (amount < 0) {
                throw new IllegalArgumentException("Share Pie の金額は 0 以上: " + org + "=" + amount);
            }
        });
        amounts = Collections.unmodifiableSortedMap(new TreeMap<>(amounts));
    }

    public static SharePie of(Map<OrganizationId, Long> amounts) {
        return new SharePie(new TreeMap<>(amounts));
    }

    public static SharePie zeros(Collection<OrganizationId> members) {
        SortedMap<OrganizationId, Long> zeros = new TreeMap<>();
        members.forEach(org -> zeros.put(org, 0L));
        return new SharePie(zeros);
    }

    public long total() {
        return amounts.values().stream().mapToLong(Long::longValue).sum();
    }

    public long get(OrganizationId org) {
        return amounts.getOrDefault(org, 0L);
    }

    public Set<OrganizationId> members() {
        return amounts.keySet();
    }

    public SharePie with(OrganizationId org, long amount) {
        SortedMap<OrganizationId, Long> next = new TreeMap<>(amounts);
        next.put(org, amount);
        return new SharePie(next);
    }

    /** 要素ごとの和。片方にしかない参加金融機関は、もう片方を 0 とみなす。 */
    public SharePie plus(SharePie other) {
        SortedMap<OrganizationId, Long> next = new TreeMap<>(amounts);
        other.amounts.forEach((org, amount) -> next.merge(org, amount, Long::sum));
        return new SharePie(next);
    }

    /** 要素ごとの差。負になる参加金融機関があれば、呼び出し側の誤り(EX-08)。 */
    public SharePie minus(SharePie other) {
        SortedMap<OrganizationId, Long> next = new TreeMap<>(amounts);
        other.amounts.forEach((org, amount) -> next.merge(org, -amount, Long::sum));
        return new SharePie(next);
    }

    /** 0 の要素を落とした組(持分の行は 1 以上だけを持つ)。 */
    public SharePie withoutZeros() {
        SortedMap<OrganizationId, Long> next = new TreeMap<>(amounts);
        next.values().removeIf(amount -> amount == 0);
        return new SharePie(next);
    }

    /**
     * 金額をこの組の比率で按分する(UC-016 BR-005、最大剰余方式)。
     *
     * <p>各参加金融機関の正確な値(額 × 持分 ÷ 持分の合計)を 1 円未満で切り捨て、残った端数を、切り捨てた小数部の大きい
     * 参加金融機関から 1 円ずつ配る。小数部が同じなら持分の大きい順、それも同じなら登録の古い順(ID の小さい順)。
     * 配分の合計は按分した額に等しく、各値は正確な値の切り捨て以上・切り上げ以下になる(EX-05)。
     *
     * @throws IllegalStateException 持分の合計が 0 のとき(EX-06、按分できない)
     */
    public SharePie prorate(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("按分する額は 0 以上: " + amount);
        }
        long total = total();
        if (total == 0) {
            throw new IllegalStateException("持分の合計が 0 の Share Pie では按分できない(EX-06)");
        }
        record Part(OrganizationId org, long share, long floor, BigInteger remainder) {}
        BigInteger x = BigInteger.valueOf(amount);
        BigInteger t = BigInteger.valueOf(total);
        List<Part> parts = amounts.entrySet().stream()
                .map(e -> {
                    BigInteger[] qr = x.multiply(BigInteger.valueOf(e.getValue())).divideAndRemainder(t);
                    return new Part(e.getKey(), e.getValue(), qr[0].longValueExact(), qr[1]);
                })
                .sorted(Comparator.comparing(Part::remainder)
                        .reversed()
                        .thenComparing(Comparator.comparingLong(Part::share).reversed())
                        .thenComparing(Part::org))
                .toList();
        long left = amount - parts.stream().mapToLong(Part::floor).sum();
        SortedMap<OrganizationId, Long> result = new TreeMap<>();
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            result.put(part.org(), part.floor() + (i < left ? 1 : 0));
        }
        return new SharePie(result);
    }
}
