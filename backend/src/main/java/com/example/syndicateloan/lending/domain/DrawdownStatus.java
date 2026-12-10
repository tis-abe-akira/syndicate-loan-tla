package com.example.syndicateloan.lending.domain;

/** ドローダウンの状態(Drawdown.tla の ddStatus)。NONE は「行がない」で表す。 */
public enum DrawdownStatus {
    REQUESTED,
    EXECUTED,
    CANCELLED;

    public boolean canMoveTo(DrawdownStatus next) {
        // 実行(Execute)か取消(Cancel)。どちらも終わりの状態
        return this == REQUESTED && next != REQUESTED;
    }
}
