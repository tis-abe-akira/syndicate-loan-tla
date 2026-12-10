package com.example.syndicateloan.shared.domain;

/**
 * 操作を拒んだ理由のコード。API の Problem Details の {@code code} にそのまま出る。
 *
 * <p>{@link Kind} は拒んだ理由の種類で、Web の層が HTTP の状態コードに対応づける(NOT_FOUND → 404、CONFLICT → 409、
 * INVALID → 422)。CONFLICT は「今の状態ではできない」、INVALID は「入力が業務ルールに合わない」。
 */
public enum ErrorCode {
    // 共通
    ORGANIZATION_NOT_FOUND(Kind.NOT_FOUND),
    ORGANIZATION_NAME_TAKEN(Kind.CONFLICT),
    ORGANIZATION_KIND_MISMATCH(Kind.INVALID),
    INVALID_TRANSITION(Kind.CONFLICT),
    APPROVAL_NOT_FOUND(Kind.NOT_FOUND),
    APPROVAL_NOT_IN_REVIEW(Kind.CONFLICT),
    /** 楽観的排他制御の衝突(BR-30)。集約の根の version が読んだときから変わっていた。 */
    CONCURRENT_UPDATE(Kind.CONFLICT),

    // 組成(Formation.tla)
    DEAL_NOT_FOUND(Kind.NOT_FOUND),
    INVALID_DEAL(Kind.INVALID),
    DEAL_NOT_PREPARING(Kind.CONFLICT),
    ALREADY_PARTICIPATING(Kind.CONFLICT),
    PARTICIPANT_NOT_FOUND(Kind.NOT_FOUND),
    /** 組成の稟議の起案以降は参加の回答を変えられない(F-1、FixParticipationLock)。 */
    PARTICIPATION_LOCKED(Kind.CONFLICT),
    /** 謝絶で無効になった組成の稟議は決裁できない(F-2、FixApprovalGuard)。 */
    FORMATION_APPROVAL_VOIDED(Kind.CONFLICT),
    INVALID_COMMITMENT(Kind.INVALID),
    INVALID_FACILITY_PERIOD(Kind.INVALID),
    SHARE_HOLDER_NOT_PARTICIPANT(Kind.INVALID),
    NO_ACCEPTED_INVESTOR(Kind.INVALID),
    /** 持分が今の応諾額で裏付けられない(UC-015 A5、F-1 の起案時の再検証)。 */
    SHARES_NOT_BACKED(Kind.INVALID),
    EMPTY_COMMITMENT(Kind.INVALID),
    FACILITY_NOT_DRAFTED(Kind.CONFLICT),

    // ドローダウン(Drawdown.tla)
    FACILITY_NOT_FOUND(Kind.NOT_FOUND),
    DRAWDOWN_NOT_FOUND(Kind.NOT_FOUND),
    DRAWDOWN_ALREADY_REQUESTED(Kind.CONFLICT),
    AMOUNT_EXCEEDS_AVAILABLE(Kind.INVALID),
    INVALID_DRAWDOWN_TERMS(Kind.INVALID),
    DRAWDOWN_DATE_OUT_OF_RANGE(Kind.INVALID),
    /** 按分した依頼額が拠出の余地を超える。担当者が依頼額を指定する(UC-016 A6)。 */
    SPLIT_EXCEEDS_ROOM(Kind.INVALID),
    INVALID_SPLIT(Kind.INVALID),
    DRAWDOWN_NOT_REQUESTED(Kind.CONFLICT),
    NOT_A_LENDER(Kind.NOT_FOUND),
    ANSWER_ALREADY_CONFIRMED(Kind.CONFLICT),
    /** 回答の稟議の起案で、見ていた依頼額の版が今の版と違う(UC-017 BR-005)。 */
    REVISION_MISMATCH(Kind.CONFLICT),
    APPROVAL_IN_PROGRESS(Kind.CONFLICT),
    INVALID_ANSWER(Kind.INVALID),
    EXCEEDS_ROOM(Kind.INVALID),
    ANSWERS_PENDING(Kind.CONFLICT),
    CONTRIBUTIONS_MATCH_AMOUNT(Kind.CONFLICT),
    CONTRIBUTIONS_DO_NOT_MATCH_AMOUNT(Kind.CONFLICT),
    /** 指定し直した後の合計が引き出す額と違う(F-3、FixRespecify)。 */
    RESPECIFIED_TOTAL_MISMATCH(Kind.INVALID),
    NOT_EXECUTION_DATE(Kind.CONFLICT),

    // 返済(Repayment.tla)
    SCHEDULE_ITEM_NOT_FOUND(Kind.NOT_FOUND),
    ROW_ALREADY_PAID(Kind.CONFLICT),
    ROW_NOT_DUE(Kind.CONFLICT),
    /** 同じドローダウンの、返済日の古い行が未入金(F-5、FixPayInOrder)。 */
    EARLIER_ROW_UNPAID(Kind.CONFLICT),
    PAYMENT_AMOUNT_MISMATCH(Kind.INVALID),
    INVALID_RECEIVED_DATE(Kind.INVALID);

    public enum Kind {
        NOT_FOUND,
        CONFLICT,
        INVALID
    }

    private final Kind kind;

    ErrorCode(Kind kind) {
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
