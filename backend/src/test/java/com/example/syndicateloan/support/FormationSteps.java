package com.example.syndicateloan.support;

import java.util.List;
import java.util.Map;

/**
 * 組成の手順を HTTP で進める。借り手・リード銀行・出資者 2 社の組織を作り、融資案件に出資者を招く。
 * 金額の単位は円。期間はテストの「今日」(2026-12-01)を含む 2026-12-01〜2028-12-31。
 */
public final class FormationSteps {

    public final Api api;
    public final long borrower;
    public final long lead;
    public final long investorA;
    public final long investorB;
    public final long dealId;

    public FormationSteps(Api api) {
        this.api = api;
        this.borrower = api.organization("BORROWER");
        this.lead = api.organization("FINANCIAL_INSTITUTION");
        this.investorA = api.organization("FINANCIAL_INSTITUTION");
        this.investorB = api.organization("FINANCIAL_INSTITUTION");
        this.dealId = api.post("/api/deals", Map.of(
                        "borrowerOrganizationId", borrower,
                        "leadOrganizationId", lead,
                        "purpose", "運転資金",
                        "currency", "JPY"))
                .expect(201)
                .id("$.id");
        invite(investorA);
        invite(investorB);
    }

    public Api.Response invite(long investor) {
        return api.post(deal("/participants"), Map.of("organizationId", investor));
    }

    public Api.Response accept(long investor, long amount) {
        return api.put(
                deal("/participants/" + investor + "/answer"), Map.of("answer", "ACCEPTED", "commitmentAmount", amount));
    }

    public Api.Response declineParticipation(long investor) {
        return api.put(deal("/participants/" + investor + "/answer"), Map.of("answer", "DECLINED"));
    }

    /** ファシリティを組成・修正する。shares は組織 ID と持分の組(リード銀行の分を含めてよい)。 */
    public Api.Response form(Map<Long, Long> shares) {
        List<Map<String, Long>> list = shares.entrySet().stream()
                .map(e -> Map.of("organizationId", e.getKey(), "amount", e.getValue()))
                .toList();
        return api.put(deal("/facility"), Map.of("startDate", "2026-12-01", "endDate", "2028-12-31", "shares", list));
    }

    public Api.Response submit() {
        return api.post(deal("/formation-approvals"));
    }

    /** 判断待ちの組成の稟議(最後に起案したもの)の ID。 */
    public long latestApproval() {
        List<Number> ids = api.get(deal("")).read("$.approvals[*].id");
        return ids.get(ids.size() - 1).longValue();
    }

    public Api.Response decide(long approvalId, String decision) {
        return api.post(deal("/formation-approvals/" + approvalId + "/decision"), Map.of("decision", decision));
    }

    public Api.Response view() {
        return api.get(deal(""));
    }

    /** 出資者 A・B が応諾し、持分(A、B、リード銀行)で組成して、稟議の承認で FIXED にする。ファシリティの ID を返す。 */
    public long fix(long shareA, long shareB, long leadShare) {
        accept(investorA, shareA).expect(200);
        accept(investorB, shareB).expect(200);
        form(Map.of(investorA, shareA, investorB, shareB, lead, leadShare)).expect(200);
        submit().expect(200);
        return decide(latestApproval(), "APPROVE").expect(200).id("$.facility.id");
    }

    private String deal(String path) {
        return "/api/deals/" + dealId + path;
    }
}
