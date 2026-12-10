package com.example.syndicateloan.lending.domain;

import com.example.syndicateloan.shared.domain.SharePie;

/**
 * ローン(loan と loan_share)。ファシリティに 1 つで、初回の実行で作る(UC-018 BR-003)。
 * 持分は参加金融機関ごとの元本の残高で、引き出していない参加金融機関も 0 で持つ。元本の残高は持分の合計。
 */
public record Loan(long id, LoanStatus status, SharePie shares) {}
