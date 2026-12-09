package com.example.syndicateloan.support;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** FIXED のファシリティの貸出(ドローダウンと返済)を HTTP で進める。 */
public final class LendingSteps {

    private final Api api;
    public final long facilityId;

    public LendingSteps(Api api, long facilityId) {
        this.api = api;
        this.facilityId = facilityId;
    }

    public Api.Response view() {
        return api.get(facility(""));
    }

    /** ドローダウンを依頼する。requested が null なら、ファシリティの持分で按分した依頼額になる。 */
    public Api.Response request(
            long amount, String rate, String drawdownDate, int termMonths, String method, Map<Long, Long> requested) {
        Map<String, Object> body = new HashMap<>();
        body.put("amount", amount);
        body.put("annualInterestRate", rate);
        body.put("drawdownDate", drawdownDate);
        body.put("termMonths", termMonths);
        body.put("repaymentMethod", method);
        if (requested != null) {
            body.put("requested", amounts(requested));
        }
        return api.post(facility("/drawdowns"), body);
    }

    /** 最後に依頼したドローダウンの ID。 */
    public long latestDrawdown() {
        List<Number> ids = view().read("$.drawdowns[*].id");
        return ids.get(ids.size() - 1).longValue();
    }

    public int revision(long drawdownId, long lender) {
        return this.<Integer>contribution(drawdownId, lender, "requestRevision");
    }

    public <T> T contribution(long drawdownId, long lender, String field) {
        List<T> values = view().read(
                "$.drawdowns[?(@.id == " + drawdownId + ")].contributions[?(@.organizationId == " + lender + ")]." + field);
        return values.get(0);
    }

    public Api.Response draft(long drawdownId, long lender, String answer, long amount, int revision) {
        return api.post(
                facility("/drawdowns/" + drawdownId + "/contributions/" + lender + "/approvals"),
                Map.of("answer", answer, "amount", amount, "requestRevision", revision));
    }

    /** その参加金融機関が最後に起案した回答の稟議の ID。 */
    public long latestApproval(long drawdownId, long lender) {
        List<Number> ids = view().read(
                "$.drawdowns[?(@.id == " + drawdownId + ")].approvals[?(@.organizationId == " + lender + ")].id");
        return ids.get(ids.size() - 1).longValue();
    }

    public Api.Response decide(long approvalId, String decision) {
        return api.post(facility("/contribution-approvals/" + approvalId + "/decision"), Map.of("decision", decision));
    }

    /** 今の版で回答の稟議を起案し、決裁まで進める。 */
    public Api.Response answer(long drawdownId, long lender, String answer, long amount, String decision) {
        draft(drawdownId, lender, answer, amount, revision(drawdownId, lender)).expect(200);
        return decide(latestApproval(drawdownId, lender), decision).expect(200);
    }

    public Api.Response respecify(long drawdownId, Map<Long, Long> changes) {
        return api.put(facility("/drawdowns/" + drawdownId + "/requested-amounts"), Map.of("changes", amounts(changes)));
    }

    public Api.Response execute(long drawdownId) {
        return api.post(facility("/drawdowns/" + drawdownId + "/execution"));
    }

    /** ドローダウンの返済予定表の行の ID(回の順)。 */
    public List<Long> scheduleItems(long drawdownId) {
        List<Number> ids = view().read("$.drawdowns[?(@.id == " + drawdownId + ")].schedule[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    /** 返済予定表の行の元本と利息の合計(入金額)。 */
    public long due(long scheduleItemId) {
        Api.Response v = view();
        List<Number> principal = v.read("$.drawdowns[*].schedule[?(@.id == " + scheduleItemId + ")].principal");
        List<Number> interest = v.read("$.drawdowns[*].schedule[?(@.id == " + scheduleItemId + ")].interest");
        return principal.get(0).longValue() + interest.get(0).longValue();
    }

    public Api.Response pay(long scheduleItemId, String receivedOn) {
        return api.post(
                facility("/schedule-items/" + scheduleItemId + "/repayment"),
                Map.of("receivedOn", receivedOn, "amount", due(scheduleItemId)));
    }

    public Api.Response overdueCheck() {
        return api.post(facility("/overdue-check"));
    }

    public long loanShare(long lender) {
        List<Number> amounts = view().read("$.loan.shares[?(@.organizationId == " + lender + ")].amount");
        return amounts.get(0).longValue();
    }

    private static List<Map<String, Long>> amounts(Map<Long, Long> amounts) {
        return amounts.entrySet().stream()
                .map(e -> Map.of("organizationId", e.getKey(), "amount", e.getValue()))
                .toList();
    }

    private String facility(String path) {
        return "/api/facilities/" + facilityId + path;
    }
}
