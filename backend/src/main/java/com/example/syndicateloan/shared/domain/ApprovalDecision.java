package com.example.syndicateloan.shared.domain;

/** 稟議の最終決裁の結果。稟議の中身(経路・合議)は持たず、結果だけを受ける(docs/data-model.md)。 */
public enum ApprovalDecision {
    APPROVE,
    REJECT,
    REMAND
}
