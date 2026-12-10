package com.example.syndicateloan.shared.domain;

/** 業務ルールで操作を拒んだ理由。呼び出し側は {@link #code()} で分岐し、{@link #detail()} は人が読む説明。 */
public record DomainError(ErrorCode code, String detail) {}
