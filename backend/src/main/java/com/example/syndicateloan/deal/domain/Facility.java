package com.example.syndicateloan.deal.domain;

import com.example.syndicateloan.shared.domain.SharePie;
import java.time.LocalDate;

/**
 * 組成中・組成済みのファシリティ(facility と facility_share)。持分は 1 以上の行だけを持つ。
 * コミットメント額は持分の合計(UC-015 BR-002)。FIXED の後は変えない(Prop_FixedIsFrozen)。
 */
public record Facility(long id, LocalDate startDate, LocalDate endDate, FacilityStatus status, SharePie shares) {

    public long commitment() {
        return shares.total();
    }
}
