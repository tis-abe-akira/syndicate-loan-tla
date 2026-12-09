package com.example.syndicateloan.shared.web;

import com.example.syndicateloan.shared.domain.ApprovalDecision;
import jakarta.validation.constraints.NotNull;

/** 稟議の最終決裁の結果を受ける要求。 */
public record DecisionRequest(@NotNull ApprovalDecision decision) {}
