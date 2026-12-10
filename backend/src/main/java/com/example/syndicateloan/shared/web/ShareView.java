package com.example.syndicateloan.shared.web;

import com.example.syndicateloan.shared.domain.SharePie;
import java.util.List;
import java.util.Map;

/** 組織ごとの金額の 1 行(持分・拠出・配分)。画面に出すため組織名を添える。 */
public record ShareView(long organizationId, String organizationName, long amount) {

    public static List<ShareView> listOf(SharePie pie, Map<Long, String> names) {
        return pie.amounts().entrySet().stream()
                .map(e -> new ShareView(e.getKey().value(), names.get(e.getKey().value()), e.getValue()))
                .toList();
    }
}
