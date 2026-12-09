package com.example.syndicateloan.lending.domain;

import com.example.syndicateloan.shared.domain.SharePie;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 返済予定表の 1 行への入金(repayment と repayment_distribution)。入金の額は行の元本・利息そのもの。
 * 配分は入金の時点のローンの持分で按分したもの(UC-019 BR-004)で、合計は行の額に 1 円の差もなく等しい。
 */
public record Repayment(
        long id,
        LocalDate receivedOn,
        LocalDateTime recordedAt,
        SharePie principalDistribution,
        SharePie interestDistribution) {}
