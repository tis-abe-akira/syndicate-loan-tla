package com.example.syndicateloan.deal.domain;

import com.example.syndicateloan.shared.domain.OrganizationId;

/**
 * 融資案件の参加者(deal_participant)。応諾額(Formation.tla の offer)は、応諾した出資者だけが 1 以上で持ち、
 * それ以外は 0(DB では NULL)。リード銀行はいつも ACCEPTED で、持分を応諾額で裏付けない(spec の leadShare)。
 */
public record Participant(
        OrganizationId organizationId, ParticipantRole role, ParticipationStatus status, long commitmentAmount) {

    public Participant {
        boolean committed = role == ParticipantRole.INVESTOR && status == ParticipationStatus.ACCEPTED;
        if (committed ? commitmentAmount < 1 : commitmentAmount != 0) {
            throw new IllegalArgumentException("応諾額は応諾した出資者だけが 1 以上で持つ: " + this);
        }
        if (role == ParticipantRole.LEAD_ARRANGER && status != ParticipationStatus.ACCEPTED) {
            throw new IllegalArgumentException("リード銀行はいつも ACCEPTED: " + this);
        }
    }

    static Participant lead(OrganizationId org) {
        return new Participant(org, ParticipantRole.LEAD_ARRANGER, ParticipationStatus.ACCEPTED, 0);
    }

    static Participant invited(OrganizationId org) {
        return new Participant(org, ParticipantRole.INVESTOR, ParticipationStatus.INVITED, 0);
    }

    /** この参加者の持分 share が、今の参加の回答で裏付けられているか(Formation.tla の SharesBacked)。 */
    public boolean backs(long share) {
        return role == ParticipantRole.LEAD_ARRANGER
                || share == 0
                || (status == ParticipationStatus.ACCEPTED && share <= commitmentAmount);
    }
}
