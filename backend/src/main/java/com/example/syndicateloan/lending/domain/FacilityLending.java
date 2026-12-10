package com.example.syndicateloan.lending.domain;

import static com.example.syndicateloan.shared.domain.ErrorCode.AMOUNT_EXCEEDS_AVAILABLE;
import static com.example.syndicateloan.shared.domain.ErrorCode.ANSWERS_PENDING;
import static com.example.syndicateloan.shared.domain.ErrorCode.ANSWER_ALREADY_CONFIRMED;
import static com.example.syndicateloan.shared.domain.ErrorCode.APPROVAL_IN_PROGRESS;
import static com.example.syndicateloan.shared.domain.ErrorCode.APPROVAL_NOT_FOUND;
import static com.example.syndicateloan.shared.domain.ErrorCode.APPROVAL_NOT_IN_REVIEW;
import static com.example.syndicateloan.shared.domain.ErrorCode.CONTRIBUTIONS_DO_NOT_MATCH_AMOUNT;
import static com.example.syndicateloan.shared.domain.ErrorCode.CONTRIBUTIONS_MATCH_AMOUNT;
import static com.example.syndicateloan.shared.domain.ErrorCode.DRAWDOWN_ALREADY_REQUESTED;
import static com.example.syndicateloan.shared.domain.ErrorCode.DRAWDOWN_DATE_OUT_OF_RANGE;
import static com.example.syndicateloan.shared.domain.ErrorCode.DRAWDOWN_NOT_FOUND;
import static com.example.syndicateloan.shared.domain.ErrorCode.DRAWDOWN_NOT_REQUESTED;
import static com.example.syndicateloan.shared.domain.ErrorCode.EARLIER_ROW_UNPAID;
import static com.example.syndicateloan.shared.domain.ErrorCode.EXCEEDS_ROOM;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_ANSWER;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_RECEIVED_DATE;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_SPLIT;
import static com.example.syndicateloan.shared.domain.ErrorCode.INVALID_TRANSITION;
import static com.example.syndicateloan.shared.domain.ErrorCode.NOT_A_LENDER;
import static com.example.syndicateloan.shared.domain.ErrorCode.NOT_EXECUTION_DATE;
import static com.example.syndicateloan.shared.domain.ErrorCode.PAYMENT_AMOUNT_MISMATCH;
import static com.example.syndicateloan.shared.domain.ErrorCode.RESPECIFIED_TOTAL_MISMATCH;
import static com.example.syndicateloan.shared.domain.ErrorCode.REVISION_MISMATCH;
import static com.example.syndicateloan.shared.domain.ErrorCode.ROW_ALREADY_PAID;
import static com.example.syndicateloan.shared.domain.ErrorCode.ROW_NOT_DUE;
import static com.example.syndicateloan.shared.domain.ErrorCode.SCHEDULE_ITEM_NOT_FOUND;
import static com.example.syndicateloan.shared.domain.ErrorCode.SPLIT_EXCEEDS_ROOM;

import com.example.syndicateloan.shared.domain.ApprovalDecision;
import com.example.syndicateloan.shared.domain.DomainError;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.Result;
import com.example.syndicateloan.shared.domain.SharePie;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * ファシリティの貸出の集約(根は facility、排他は facility.version)。FIXED のファシリティの持分(変わらない)、ローンと
 * その持分、ドローダウン(拠出・回答の稟議・返済予定表・入金)を持つ。
 *
 * <p>操作は spec/Drawdown.tla と spec/Repayment.tla のアクションに対応し、修正案(FixRespecify、FixRejectedAnswer、
 * FixPayInOrder、FixOverdue)を入れたガードで判定する。参加金融機関(Lenders)はファシリティの持分を持つ組織。
 */
public record FacilityLending(
        long facilityId,
        int version,
        LocalDate startDate,
        LocalDate endDate,
        SharePie facilityShares,
        Optional<Loan> loan,
        List<Drawdown> drawdowns) {

    public FacilityLending {
        drawdowns = List.copyOf(drawdowns);
    }

    // ------------------------------------------------------------------ 導く値

    public Set<OrganizationId> lenders() {
        return facilityShares.members();
    }

    /** ローンの持分。ローンがまだなければ、全員 0。 */
    public SharePie loanShares() {
        return loan.map(Loan::shares).orElseGet(() -> SharePie.zeros(lenders()));
    }

    /** 利用可能額 = コミットメント額 − 元本の残高(UC-016 BR-001、回転型)。 */
    public long available() {
        return facilityShares.total() - loanShares().total();
    }

    /** 拠出の余地 = ファシリティの持分 − ローンの持分(UC-016 BR-002)。 */
    public long room(OrganizationId lender) {
        return facilityShares.get(lender) - loanShares().get(lender);
    }

    public Optional<Drawdown> requestedDrawdown() {
        return drawdowns.stream().filter(d -> d.status() == DrawdownStatus.REQUESTED).findFirst();
    }

    public Optional<Drawdown> drawdown(long drawdownId) {
        return drawdowns.stream().filter(d -> d.id() == drawdownId).findFirst();
    }

    /** 返済日を過ぎて入金のない行がある(Repayment.tla の HasOverdue)。 */
    public boolean hasOverdue(LocalDate today) {
        return drawdowns.stream()
                .flatMap(d -> d.schedule().stream())
                .anyMatch(item -> item.isOverdue(today));
    }

    // ------------------------------------------------------------------ ドローダウン(Drawdown.tla)

    /**
     * ドローダウンを依頼する(Request、UC-016)。依頼額は、指定がなければ引き出す額をファシリティの持分で按分して決め
     * (BR-005・BR-006)、ある参加金融機関の余地を超えるなら担当者に指定を求める(A6)。指定は余地の範囲で合計が引き出す額。
     */
    public Result<FacilityLending> requestDrawdown(
            IdGenerator ids, DrawdownTerms terms, Optional<SharePie> requested, LocalDate today) {
        if (requestedDrawdown().isPresent()) {
            return Result.err(DRAWDOWN_ALREADY_REQUESTED, "依頼中のドローダウンがある。実行か取消の後に依頼する(BR-007)");
        }
        Optional<DomainError> invalid = terms.validate();
        if (invalid.isPresent()) {
            return new Result.Err<>(invalid.get());
        }
        if (terms.amount() > available()) {
            return Result.err(AMOUNT_EXCEEDS_AVAILABLE, "引き出す額が利用可能額 " + available() + " を超える(BR-003)");
        }
        LocalDate date = terms.drawdownDate();
        if (date.isBefore(today) || date.isBefore(startDate) || date.isAfter(endDate)) {
            return Result.err(
                    DRAWDOWN_DATE_OUT_OF_RANGE,
                    "実行日は今日以降で、引き出せる期間 " + startDate + "〜" + endDate + " の中にする(BR-004)");
        }
        SharePie split;
        if (requested.isPresent()) {
            if (!lenders().containsAll(requested.get().members())) {
                return Result.err(INVALID_SPLIT, "依頼額の指定に、ファシリティの持分を持たない組織がある");
            }
            split = SharePie.zeros(lenders()).plus(requested.get());
            if (split.total() != terms.amount()) {
                return Result.err(INVALID_SPLIT, "依頼額の合計 " + split.total() + " が引き出す額と違う");
            }
        } else {
            split = facilityShares.prorate(terms.amount());
        }
        Optional<OrganizationId> over =
                split.members().stream().filter(l -> split.get(l) > room(l)).findFirst();
        if (over.isPresent()) {
            OrganizationId l = over.get();
            return Result.err(
                    SPLIT_EXCEEDS_ROOM,
                    "組織 " + l + " の依頼額 " + split.get(l) + " が拠出の余地 " + room(l) + " を超える。依頼額を指定する(A6)");
        }
        SortedMap<OrganizationId, Contribution> contributions = new TreeMap<>();
        split.amounts().forEach((lender, amount) -> contributions.put(lender, Contribution.pending(amount, 1)));
        Drawdown drawdown = new Drawdown(
                ids.next(), terms, DrawdownStatus.REQUESTED, null, contributions, List.of(), List.of());
        List<Drawdown> next = new ArrayList<>(drawdowns);
        next.add(drawdown);
        return Result.ok(with(loan, next));
    }

    /**
     * 参加金融機関が回答の稟議を起案する(DraftAnswer、UC-017)。seenRevision は回答した人が見ていた依頼額の版で、
     * 今の版と違えば拒む(BR-005)。差し戻された稟議は、同じ版で起案し直せる(FixRejectedAnswer)。
     */
    public Result<FacilityLending> draftAnswer(
            IdGenerator ids,
            long drawdownId,
            OrganizationId lender,
            ContributionAnswer answer,
            long amount,
            int seenRevision,
            LocalDateTime now) {
        Optional<Drawdown> found = drawdown(drawdownId);
        if (found.isEmpty()) {
            return Result.err(DRAWDOWN_NOT_FOUND, "ドローダウン " + drawdownId + " はこのファシリティにない");
        }
        Drawdown dd = found.get();
        if (dd.status() != DrawdownStatus.REQUESTED) {
            return Result.err(DRAWDOWN_NOT_REQUESTED, "依頼中でないドローダウンには回答できない(" + dd.status() + ")");
        }
        Contribution c = dd.contributions().get(lender);
        if (c == null) {
            return Result.err(NOT_A_LENDER, "組織 " + lender + " はこのファシリティの参加金融機関ではない");
        }
        if (!c.isPending()) {
            return Result.err(ANSWER_ALREADY_CONFIRMED, "回答はすでに確定している(BR-005)");
        }
        if (seenRevision != c.requestRevision()) {
            return Result.err(
                    REVISION_MISMATCH, "依頼額の版が " + c.requestRevision() + " に変わった。新しい依頼額を見て回答し直す(BR-005)");
        }
        if (!dd.canDraft(lender)) {
            return Result.err(APPROVAL_IN_PROGRESS, "今の依頼額への回答の稟議が進んでいる(A1)");
        }
        if (!answer.fits(c.requestedAmount(), amount)) {
            return Result.err(INVALID_ANSWER, "回答と拠出額が合わない: " + answer + " " + amount + "(A3)");
        }
        if (amount > room(lender)) {
            return Result.err(EXCEEDS_ROOM, "拠出額が拠出の余地 " + room(lender) + " を超える(A2)");
        }
        ContributionApproval approval = new ContributionApproval(
                ids.next(),
                lender,
                c.requestRevision(),
                answer,
                amount,
                ContributionApprovalStatus.IN_REVIEW,
                false,
                now,
                null);
        List<ContributionApproval> approvals = new ArrayList<>(dd.approvals());
        approvals.add(approval);
        return Result.ok(replace(dd.with(dd.status(), dd.executedAt(), dd.contributions(), approvals, dd.schedule())));
    }

    /**
     * 回答の稟議の最終決裁を受ける(ApproveAnswer / RejectAnswer / RemandAnswer)。今の稟議(ドローダウンが依頼中で、
     * 版が今の版で、回答が未確定)なら、承認で回答と拠出額を確定し、否決で辞退(0)として確定する(FixRejectedAnswer)。
     * 今の稟議でなければ、決裁を記録するだけで回答は変えない(取消・実行・指定し直しの後の承認、UC-017 BR-003・BR-005)。
     */
    public Result<FacilityLending> decideContributionApproval(
            long approvalId, ApprovalDecision decision, LocalDateTime now) {
        Optional<Drawdown> owner = drawdowns.stream()
                .filter(d -> d.approvals().stream().anyMatch(g -> g.id() == approvalId))
                .findFirst();
        if (owner.isEmpty()) {
            return Result.err(APPROVAL_NOT_FOUND, "回答の稟議 " + approvalId + " はこのファシリティにない");
        }
        Drawdown dd = owner.get();
        ContributionApproval g = dd.approvals().stream()
                .filter(a -> a.id() == approvalId)
                .findFirst()
                .orElseThrow();
        if (g.status() != ContributionApprovalStatus.IN_REVIEW) {
            return Result.err(APPROVAL_NOT_IN_REVIEW, "回答の稟議 " + approvalId + " は判断待ちでない(" + g.status() + ")");
        }
        Contribution c = dd.contributions().get(g.lender());
        boolean current = dd.status() == DrawdownStatus.REQUESTED
                && g.requestRevision() == c.requestRevision()
                && c.isPending();
        boolean confirms = current && decision != ApprovalDecision.REMAND;
        ContributionApprovalStatus outcome =
                switch (decision) {
                    case APPROVE -> ContributionApprovalStatus.APPROVED;
                    case REJECT -> ContributionApprovalStatus.REJECTED;
                    case REMAND -> ContributionApprovalStatus.REMANDED;
                };
        SortedMap<OrganizationId, Contribution> contributions = new TreeMap<>(dd.contributions());
        if (confirms) {
            contributions.put(
                    g.lender(),
                    decision == ApprovalDecision.APPROVE
                            ? c.confirm(g.answer(), g.amount())
                            : c.confirm(ContributionAnswer.DECLINED, 0));
        }
        List<ContributionApproval> approvals = dd.approvals().stream()
                .map(a -> a.id() == approvalId ? a.decide(outcome, confirms, now) : a)
                .toList();
        return Result.ok(replace(dd.with(dd.status(), dd.executedAt(), contributions, approvals, dd.schedule())));
    }

    /**
     * 依頼額を指定し直す(Respecify、UC-018 A2)。回答がそろい、確定した拠出額の合計が引き出す額と違うときにできる
     * (FixRespecify、F-3: 足りないときだけでなく超えるときも)。changes は変える参加金融機関の新しい依頼額で、
     * 「変えない参加金融機関の確定額 + 変える参加金融機関の新しい依頼額 = 引き出す額」を満たす。変えた参加金融機関は
     * 版が 1 つ進み、未回答に戻る。
     */
    public Result<FacilityLending> respecify(long drawdownId, Map<OrganizationId, Long> changes) {
        Optional<Drawdown> found = drawdown(drawdownId);
        if (found.isEmpty()) {
            return Result.err(DRAWDOWN_NOT_FOUND, "ドローダウン " + drawdownId + " はこのファシリティにない");
        }
        Drawdown dd = found.get();
        if (dd.status() != DrawdownStatus.REQUESTED) {
            return Result.err(DRAWDOWN_NOT_REQUESTED, "依頼中でないドローダウンの依頼額は変えられない(" + dd.status() + ")");
        }
        if (!dd.allAnswered()) {
            return Result.err(ANSWERS_PENDING, "回答が確定していない参加金融機関がいる(A1)");
        }
        long amount = dd.terms().amount();
        if (dd.confirmedContributions().total() == amount) {
            return Result.err(CONTRIBUTIONS_MATCH_AMOUNT, "確定した拠出額の合計が引き出す額に等しい。実行できる");
        }
        if (changes.isEmpty() || !lenders().containsAll(changes.keySet())) {
            return Result.err(INVALID_SPLIT, "指定し直す参加金融機関を、ファシリティの参加金融機関から 1 つ以上選ぶ");
        }
        for (Map.Entry<OrganizationId, Long> e : changes.entrySet()) {
            if (e.getValue() < 0 || e.getValue() > room(e.getKey())) {
                return Result.err(
                        EXCEEDS_ROOM, "組織 " + e.getKey() + " の依頼額は 0 以上、拠出の余地 " + room(e.getKey()) + " 以下にする");
            }
        }
        long kept = dd.confirmedContributions().amounts().entrySet().stream()
                .filter(e -> !changes.containsKey(e.getKey()))
                .mapToLong(Map.Entry::getValue)
                .sum();
        long changed = changes.values().stream().mapToLong(Long::longValue).sum();
        if (kept + changed != amount) {
            return Result.err(
                    RESPECIFIED_TOTAL_MISMATCH,
                    "変えない参加金融機関の確定額 " + kept + " と新しい依頼額 " + changed + " の合計が引き出す額 " + amount + " と違う");
        }
        SortedMap<OrganizationId, Contribution> contributions = new TreeMap<>(dd.contributions());
        changes.forEach((lender, requested) -> contributions.put(
                lender, Contribution.pending(requested, dd.contributions().get(lender).requestRevision() + 1)));
        return Result.ok(replace(dd.with(dd.status(), dd.executedAt(), contributions, dd.approvals(), dd.schedule())));
    }

    /**
     * ドローダウンを実行する(Execute、UC-018)。実行日の当日に、回答がそろい合計が引き出す額に等しいときだけ。
     * ローンがなければ作り(DRAFT)、持分に拠出額を足す。完済したローンは返済中に戻る(BR-009)。返済予定表を作る。
     */
    public Result<FacilityLending> execute(IdGenerator ids, long drawdownId, LocalDate today, LocalDateTime now) {
        Optional<Drawdown> found = drawdown(drawdownId);
        if (found.isEmpty()) {
            return Result.err(DRAWDOWN_NOT_FOUND, "ドローダウン " + drawdownId + " はこのファシリティにない");
        }
        Drawdown dd = found.get();
        if (!dd.status().canMoveTo(DrawdownStatus.EXECUTED)) {
            return Result.err(INVALID_TRANSITION, "依頼中でないドローダウンは実行できない(" + dd.status() + ")");
        }
        if (!today.equals(dd.terms().drawdownDate())) {
            return Result.err(NOT_EXECUTION_DATE, "実行は実行日 " + dd.terms().drawdownDate() + " の当日だけ(BR-002)");
        }
        if (!dd.allAnswered()) {
            return Result.err(ANSWERS_PENDING, "回答が確定していない参加金融機関がいる(A1)");
        }
        SharePie contributions = dd.confirmedContributions();
        if (contributions.total() != dd.terms().amount()) {
            return Result.err(
                    CONTRIBUTIONS_DO_NOT_MATCH_AMOUNT,
                    "確定した拠出額の合計 " + contributions.total() + " が引き出す額と違う。依頼額を指定し直すか取り消す");
        }
        Loan nextLoan = loan.map(l -> new Loan(
                        l.id(),
                        l.status() == LoanStatus.COMPLETED ? LoanStatus.ACTIVE : l.status(),
                        l.shares().plus(contributions)))
                .orElseGet(() -> new Loan(ids.next(), LoanStatus.DRAFT, SharePie.zeros(lenders()).plus(contributions)));
        DrawdownTerms t = dd.terms();
        List<ScheduleItem> schedule = RepaymentSchedule.build(
                        t.amount(), t.annualInterestRate(), t.termMonths(), t.method(), t.drawdownDate())
                .stream()
                .map(i -> new ScheduleItem(
                        ids.next(), i.installmentNo(), i.dueDate(), i.principal(), i.interest(), Optional.empty()))
                .toList();
        Drawdown executed =
                dd.with(DrawdownStatus.EXECUTED, now, dd.contributions(), dd.approvals(), schedule);
        return Result.ok(withLoan(nextLoan).replace(executed));
    }

    /** 依頼中のドローダウンを取り消す(Cancel、UC-018 A3・A5・A6、BR-010)。実行前ならいつでも。 */
    public Result<FacilityLending> cancel(long drawdownId) {
        Optional<Drawdown> found = drawdown(drawdownId);
        if (found.isEmpty()) {
            return Result.err(DRAWDOWN_NOT_FOUND, "ドローダウン " + drawdownId + " はこのファシリティにない");
        }
        Drawdown dd = found.get();
        if (!dd.status().canMoveTo(DrawdownStatus.CANCELLED)) {
            return Result.err(INVALID_TRANSITION, "依頼中でないドローダウンは取り消せない(" + dd.status() + ")");
        }
        return Result.ok(
                replace(dd.with(DrawdownStatus.CANCELLED, null, dd.contributions(), dd.approvals(), dd.schedule())));
    }

    // ------------------------------------------------------------------ 返済(Repayment.tla)

    /**
     * 返済予定表の 1 行への入金を記録する(RecordPayment、UC-019)。返済日が今日以前の未入金の行で、同じドローダウンの
     * それより古い行がすべて入金済みのときだけ(FixPayInOrder、F-5)。元本と利息を入金の時点のローンの持分で按分し、
     * 元本の配分だけ持分から引く。元本の残高が 0 なら完済、遅延中で他に延滞の行が残れば遅延のまま、それ以外は返済中。
     */
    public Result<FacilityLending> recordPayment(
            IdGenerator ids,
            long scheduleItemId,
            LocalDate receivedOn,
            long amount,
            LocalDate today,
            LocalDateTime now) {
        Optional<Drawdown> owner = drawdowns.stream()
                .filter(d -> d.schedule().stream().anyMatch(i -> i.id() == scheduleItemId))
                .findFirst();
        if (owner.isEmpty()) {
            return Result.err(SCHEDULE_ITEM_NOT_FOUND, "返済予定表の行 " + scheduleItemId + " はこのファシリティにない");
        }
        Drawdown dd = owner.get();
        ScheduleItem item = dd.schedule().stream()
                .filter(i -> i.id() == scheduleItemId)
                .findFirst()
                .orElseThrow();
        if (item.isPaid()) {
            return Result.err(ROW_ALREADY_PAID, "この行の入金は記録済み(BR-002)");
        }
        if (item.dueDate().isAfter(today)) {
            return Result.err(ROW_NOT_DUE, "返済日 " + item.dueDate() + " が来ていない(BR-001: 繰上返済は扱わない)");
        }
        boolean earlierUnpaid = dd.schedule().stream()
                .anyMatch(i -> !i.isPaid() && i.installmentNo() < item.installmentNo());
        if (earlierUnpaid) {
            return Result.err(EARLIER_ROW_UNPAID, "同じドローダウンの、返済日の古い行から順に記録する");
        }
        if (amount != item.principal() + item.interest()) {
            return Result.err(
                    PAYMENT_AMOUNT_MISMATCH,
                    "入金額は行の元本と利息の合計 " + (item.principal() + item.interest()) + " に等しくする(A2)");
        }
        if (receivedOn.isAfter(today) || receivedOn.isBefore(dd.terms().drawdownDate())) {
            return Result.err(INVALID_RECEIVED_DATE, "入金日は今日以前で、実行日以降にする(BR-003)");
        }
        Loan current = loan.orElseThrow();
        SharePie principal = current.shares().prorate(item.principal());
        SharePie interest = current.shares().prorate(item.interest());
        SharePie remaining = current.shares().minus(principal);
        boolean stillOverdue = drawdowns.stream()
                .flatMap(d -> d.schedule().stream())
                .anyMatch(i -> i.id() != item.id() && i.isOverdue(today));
        LoanStatus status = remaining.total() == 0
                ? LoanStatus.COMPLETED
                : current.status() == LoanStatus.OVERDUE && stillOverdue ? LoanStatus.OVERDUE : LoanStatus.ACTIVE;
        Repayment repayment = new Repayment(ids.next(), receivedOn, now, principal, interest);
        List<ScheduleItem> schedule = dd.schedule().stream()
                .map(i -> i.id() == item.id()
                        ? new ScheduleItem(
                                i.id(), i.installmentNo(), i.dueDate(), i.principal(), i.interest(), Optional.of(repayment))
                        : i)
                .toList();
        return Result.ok(withLoan(new Loan(current.id(), status, remaining))
                .replace(dd.with(dd.status(), dd.executedAt(), dd.contributions(), dd.approvals(), schedule)));
    }

    /**
     * 返済日を過ぎた未入金の行があれば、ローンを遅延にする(MarkOverdue、FR-017)。初回の入金前(DRAFT)も対象
     * (FixOverdue、F-6)。日次の処理から何度呼んでもよいように、遅延にするものがなければ集約をそのまま返す。
     */
    public Result<FacilityLending> markOverdue(LocalDate today) {
        boolean applicable = loan.map(l -> l.status() == LoanStatus.DRAFT || l.status() == LoanStatus.ACTIVE)
                        .orElse(false)
                && hasOverdue(today);
        if (!applicable) {
            return Result.ok(this);
        }
        Loan current = loan.orElseThrow();
        return Result.ok(withLoan(new Loan(current.id(), LoanStatus.OVERDUE, current.shares())));
    }

    // ------------------------------------------------------------------ 内部

    private FacilityLending replace(Drawdown changed) {
        return with(loan, drawdowns.stream().map(d -> d.id() == changed.id() ? changed : d).toList());
    }

    private FacilityLending withLoan(Loan next) {
        loan.ifPresent(l -> {
            if (l.status() != next.status() && !l.status().canMoveTo(next.status())) {
                throw new IllegalStateException("ローンの遷移ではない: " + l.status() + " -> " + next.status());
            }
        });
        return with(Optional.of(next), drawdowns);
    }

    private FacilityLending with(Optional<Loan> nextLoan, List<Drawdown> nextDrawdowns) {
        return new FacilityLending(facilityId, version, startDate, endDate, facilityShares, nextLoan, nextDrawdowns);
    }
}
