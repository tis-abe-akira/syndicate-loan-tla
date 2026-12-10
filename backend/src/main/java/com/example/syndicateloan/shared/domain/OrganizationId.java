package com.example.syndicateloan.shared.domain;

/**
 * 組織の ID。金額や他の ID と取り違えないように型を分ける。
 * 按分の端数の並び(UC-016 BR-005 の「登録の古い順」)は、この値の小さい順とする(ID は登録順に採番される)。
 */
public record OrganizationId(long value) implements Comparable<OrganizationId> {

    @Override
    public int compareTo(OrganizationId other) {
        return Long.compare(value, other.value);
    }

    @Override
    public String toString() {
        return Long.toString(value);
    }
}
