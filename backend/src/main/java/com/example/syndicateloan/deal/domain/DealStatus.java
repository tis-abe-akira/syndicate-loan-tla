package com.example.syndicateloan.deal.domain;

/** 融資案件の状態(Formation.tla の dealStatus)。遷移は修正版で起きるものだけを許す。 */
public enum DealStatus {
    PREPARING,
    FORMING,
    FORMED,
    WITHDRAWN,
    DECLINED;

    public boolean canMoveTo(DealStatus next) {
        return switch (this) {
            // 起案(SubmitRingi)、取下げ(Withdraw)、謝絶(Decline)
            case PREPARING -> next == FORMING || next == WITHDRAWN || next == DECLINED;
            // 承認(ApproveRingi)、否決・差し戻し(RejectOrRemandRingi)、謝絶(Decline)
            case FORMING -> next == FORMED || next == PREPARING || next == DECLINED;
            // Prop_TerminalIsSticky。組成済みも、この spec の範囲では先がない
            case FORMED, WITHDRAWN, DECLINED -> false;
        };
    }

    public boolean isTerminal() {
        return this == WITHDRAWN || this == DECLINED;
    }

    /** 招待・参加の回答・組成の編集ができるのは組成準備中だけ(FixParticipationLock)。 */
    public boolean isOpenForChanges() {
        return this == PREPARING;
    }
}
