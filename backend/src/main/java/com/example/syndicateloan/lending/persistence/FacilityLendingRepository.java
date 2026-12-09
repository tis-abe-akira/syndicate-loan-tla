package com.example.syndicateloan.lending.persistence;

import static com.example.syndicateloan.shared.persistence.Sql.dateTime;
import static com.example.syndicateloan.shared.persistence.Sql.longOrZero;

import com.example.syndicateloan.lending.domain.Contribution;
import com.example.syndicateloan.lending.domain.ContributionAnswer;
import com.example.syndicateloan.lending.domain.ContributionApproval;
import com.example.syndicateloan.lending.domain.ContributionApprovalStatus;
import com.example.syndicateloan.lending.domain.Drawdown;
import com.example.syndicateloan.lending.domain.DrawdownStatus;
import com.example.syndicateloan.lending.domain.DrawdownTerms;
import com.example.syndicateloan.lending.domain.FacilityLending;
import com.example.syndicateloan.lending.domain.Loan;
import com.example.syndicateloan.lending.domain.LoanStatus;
import com.example.syndicateloan.lending.domain.Repayment;
import com.example.syndicateloan.lending.domain.RepaymentMethod;
import com.example.syndicateloan.lending.domain.ScheduleItem;
import com.example.syndicateloan.shared.domain.DomainException;
import com.example.syndicateloan.shared.domain.ErrorCode;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.SharePie;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * ファシリティの貸出の集約を読み書きする。読むのは FIXED のファシリティだけ。書くときは、根(facility)の version で
 * 楽観的排他制御をし(BR-30)、子の行は読んだときの集約との差分だけを書く。ドローダウン・拠出・稟議・返済予定表・入金は
 * 消さずに行を残す。
 */
@Repository
public class FacilityLendingRepository {

    private final JdbcClient jdbc;

    public FacilityLendingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Long> findFixedIds() {
        return jdbc.sql("SELECT id FROM facility WHERE status = 'FIXED' ORDER BY id")
                .query(Long.class)
                .list();
    }

    public List<Long> findIdsWithLoan() {
        return jdbc.sql("SELECT facility_id FROM loan ORDER BY facility_id").query(Long.class).list();
    }

    public Optional<Long> dealIdOf(long facilityId) {
        return jdbc.sql("SELECT deal_id FROM facility WHERE id = ?")
                .param(facilityId)
                .query(Long.class)
                .optional();
    }

    public Optional<FacilityLending> find(long facilityId) {
        record Row(long id, LocalDate start, LocalDate end, int version) {}
        Optional<Row> facility = jdbc.sql(
                        "SELECT id, start_date, end_date, version FROM facility WHERE id = ? AND status = 'FIXED'")
                .param(facilityId)
                .query((rs, n) -> new Row(
                        rs.getLong("id"),
                        rs.getObject("start_date", LocalDate.class),
                        rs.getObject("end_date", LocalDate.class),
                        rs.getInt("version")))
                .optional();
        return facility.map(row -> new FacilityLending(
                row.id(),
                row.version(),
                row.start(),
                row.end(),
                pie("SELECT organization_id, amount FROM facility_share WHERE facility_id = ?", facilityId),
                loan(facilityId),
                drawdowns(facilityId)));
    }

    /**
     * 操作の後の集約を書く。before は読んだときの集約で、その version が DB の version と違えば、別の操作が先に
     * 書いたので何も書かずに {@link ErrorCode#CONCURRENT_UPDATE} で拒む。
     */
    public void update(FacilityLending before, FacilityLending after) {
        int updated = jdbc.sql("UPDATE facility SET version = version + 1 WHERE id = ? AND version = ?")
                .params(after.facilityId(), before.version())
                .update();
        if (updated == 0) {
            throw new DomainException(
                    ErrorCode.CONCURRENT_UPDATE, "ファシリティ " + after.facilityId() + " は別の操作で変わった。読み直してやり直す");
        }
        after.loan().ifPresent(loan -> syncLoan(after.facilityId(), before.loan(), loan));
        Map<Long, Drawdown> old =
                before.drawdowns().stream().collect(Collectors.toMap(Drawdown::id, Function.identity()));
        for (Drawdown dd : after.drawdowns()) {
            Drawdown previous = old.get(dd.id());
            if (previous == null) {
                insertDrawdown(after.facilityId(), dd);
            } else if (!previous.equals(dd)) {
                syncDrawdown(previous, dd);
            }
        }
    }

    // ------------------------------------------------------------------ 書く

    private void syncLoan(long facilityId, Optional<Loan> before, Loan after) {
        if (before.isEmpty()) {
            jdbc.sql("INSERT INTO loan (id, facility_id, status) VALUES (?, ?, ?)")
                    .params(after.id(), facilityId, after.status().name())
                    .update();
            after.shares().amounts().forEach((org, amount) -> jdbc.sql(
                            "INSERT INTO loan_share (loan_id, organization_id, amount) VALUES (?, ?, ?)")
                    .params(after.id(), org.value(), amount)
                    .update());
            return;
        }
        if (before.get().status() != after.status()) {
            jdbc.sql("UPDATE loan SET status = ? WHERE id = ?")
                    .params(after.status().name(), after.id())
                    .update();
        }
        after.shares().amounts().forEach((org, amount) -> {
            if (before.get().shares().get(org) != amount) {
                jdbc.sql("UPDATE loan_share SET amount = ? WHERE loan_id = ? AND organization_id = ?")
                        .params(amount, after.id(), org.value())
                        .update();
            }
        });
    }

    private void insertDrawdown(long facilityId, Drawdown dd) {
        DrawdownTerms t = dd.terms();
        jdbc.sql("INSERT INTO drawdown (id, facility_id, amount, annual_interest_rate, drawdown_date, term_months,"
                        + " repayment_method, status, executed_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")
                .params(
                        dd.id(),
                        facilityId,
                        t.amount(),
                        t.annualInterestRate(),
                        t.drawdownDate(),
                        t.termMonths(),
                        t.method().name(),
                        dd.status().name(),
                        dd.executedAt())
                .update();
        dd.contributions().forEach((lender, c) -> jdbc.sql(
                        "INSERT INTO drawdown_contribution (drawdown_id, organization_id, requested_amount,"
                                + " request_revision, answer, answered_amount) VALUES (?, ?, ?, ?, ?, ?)")
                .params(dd.id(), lender.value(), c.requestedAmount(), c.requestRevision(), c.answer().name(), answered(c))
                .update());
        dd.approvals().forEach(g -> insertApproval(dd.id(), g));
        dd.schedule().forEach(item -> insertScheduleItem(dd.id(), item));
    }

    private void syncDrawdown(Drawdown before, Drawdown after) {
        if (before.status() != after.status()) {
            jdbc.sql("UPDATE drawdown SET status = ?, executed_at = ? WHERE id = ?")
                    .params(after.status().name(), after.executedAt(), after.id())
                    .update();
        }
        after.contributions().forEach((lender, c) -> {
            if (!c.equals(before.contributions().get(lender))) {
                jdbc.sql("UPDATE drawdown_contribution SET requested_amount = ?, request_revision = ?, answer = ?,"
                                + " answered_amount = ? WHERE drawdown_id = ? AND organization_id = ?")
                        .params(
                                c.requestedAmount(),
                                c.requestRevision(),
                                c.answer().name(),
                                answered(c),
                                after.id(),
                                lender.value())
                        .update();
            }
        });
        Map<Long, ContributionApproval> approvals =
                before.approvals().stream().collect(Collectors.toMap(ContributionApproval::id, Function.identity()));
        for (ContributionApproval g : after.approvals()) {
            ContributionApproval previous = approvals.get(g.id());
            if (previous == null) {
                insertApproval(after.id(), g);
            } else if (!previous.equals(g)) {
                jdbc.sql("UPDATE contribution_approval SET status = ?, applied = ?, decided_at = ? WHERE id = ?")
                        .params(g.status().name(), g.applied(), g.decidedAt(), g.id())
                        .update();
            }
        }
        Map<Long, ScheduleItem> items =
                before.schedule().stream().collect(Collectors.toMap(ScheduleItem::id, Function.identity()));
        for (ScheduleItem item : after.schedule()) {
            ScheduleItem previous = items.get(item.id());
            if (previous == null) {
                insertScheduleItem(after.id(), item);
            } else if (previous.repayment().isEmpty() && item.repayment().isPresent()) {
                insertRepayment(item.id(), item.repayment().get());
            }
        }
    }

    private void insertApproval(long drawdownId, ContributionApproval g) {
        jdbc.sql("INSERT INTO contribution_approval (id, drawdown_id, organization_id, request_revision, answer, amount,"
                        + " status, applied, submitted_at, decided_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
                .params(
                        g.id(),
                        drawdownId,
                        g.lender().value(),
                        g.requestRevision(),
                        g.answer().name(),
                        g.amount(),
                        g.status().name(),
                        g.applied(),
                        g.submittedAt(),
                        g.decidedAt())
                .update();
    }

    private void insertScheduleItem(long drawdownId, ScheduleItem item) {
        jdbc.sql("INSERT INTO repayment_schedule_item (id, drawdown_id, installment_no, due_date, principal, interest)"
                        + " VALUES (?, ?, ?, ?, ?, ?)")
                .params(item.id(), drawdownId, item.installmentNo(), item.dueDate(), item.principal(), item.interest())
                .update();
        item.repayment().ifPresent(r -> insertRepayment(item.id(), r));
    }

    private void insertRepayment(long scheduleItemId, Repayment r) {
        jdbc.sql("INSERT INTO repayment (id, schedule_item_id, received_on, recorded_at) VALUES (?, ?, ?, ?)")
                .params(r.id(), scheduleItemId, r.receivedOn(), r.recordedAt())
                .update();
        r.principalDistribution().members().forEach(org -> jdbc.sql(
                        "INSERT INTO repayment_distribution (repayment_id, organization_id, principal, interest)"
                                + " VALUES (?, ?, ?, ?)")
                .params(r.id(), org.value(), r.principalDistribution().get(org), r.interestDistribution().get(org))
                .update());
    }

    private static Long answered(Contribution c) {
        return c.isPending() ? null : c.answeredAmount();
    }

    // ------------------------------------------------------------------ 読む

    private SharePie pie(String sql, long id) {
        SortedMap<OrganizationId, Long> amounts = new TreeMap<>();
        jdbc.sql(sql).param(id).query(rs -> {
            amounts.put(new OrganizationId(rs.getLong("organization_id")), rs.getLong("amount"));
        });
        return new SharePie(amounts);
    }

    private Optional<Loan> loan(long facilityId) {
        record Row(long id, String status) {}
        return jdbc.sql("SELECT id, status FROM loan WHERE facility_id = ?")
                .param(facilityId)
                .query((rs, n) -> new Row(rs.getLong("id"), rs.getString("status")))
                .optional()
                .map(row -> new Loan(
                        row.id(),
                        LoanStatus.valueOf(row.status()),
                        pie("SELECT organization_id, amount FROM loan_share WHERE loan_id = ?", row.id())));
    }

    private List<Drawdown> drawdowns(long facilityId) {
        record Row(long id, DrawdownTerms terms, DrawdownStatus status, LocalDateTime executedAt) {}
        List<Row> rows = jdbc.sql("SELECT * FROM drawdown WHERE facility_id = ? ORDER BY id")
                .param(facilityId)
                .query((rs, n) -> new Row(
                        rs.getLong("id"),
                        new DrawdownTerms(
                                rs.getLong("amount"),
                                rs.getBigDecimal("annual_interest_rate"),
                                rs.getObject("drawdown_date", LocalDate.class),
                                rs.getInt("term_months"),
                                RepaymentMethod.valueOf(rs.getString("repayment_method"))),
                        DrawdownStatus.valueOf(rs.getString("status")),
                        dateTime(rs, "executed_at")))
                .list();
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, SortedMap<OrganizationId, Contribution>> contributions = new HashMap<>();
        jdbc.sql("SELECT c.* FROM drawdown_contribution c JOIN drawdown d ON d.id = c.drawdown_id WHERE d.facility_id = ?")
                .param(facilityId)
                .query(rs -> {
                    contributions
                            .computeIfAbsent(rs.getLong("drawdown_id"), k -> new TreeMap<>())
                            .put(
                                    new OrganizationId(rs.getLong("organization_id")),
                                    new Contribution(
                                            rs.getLong("requested_amount"),
                                            rs.getInt("request_revision"),
                                            ContributionAnswer.valueOf(rs.getString("answer")),
                                            longOrZero(rs, "answered_amount")));
                });
        Map<Long, List<ContributionApproval>> approvals = new HashMap<>();
        jdbc.sql("SELECT g.* FROM contribution_approval g JOIN drawdown d ON d.id = g.drawdown_id"
                        + " WHERE d.facility_id = ? ORDER BY g.id")
                .param(facilityId)
                .query(rs -> {
                    approvals
                            .computeIfAbsent(rs.getLong("drawdown_id"), k -> new ArrayList<>())
                            .add(new ContributionApproval(
                                    rs.getLong("id"),
                                    new OrganizationId(rs.getLong("organization_id")),
                                    rs.getInt("request_revision"),
                                    ContributionAnswer.valueOf(rs.getString("answer")),
                                    rs.getLong("amount"),
                                    ContributionApprovalStatus.valueOf(rs.getString("status")),
                                    rs.getBoolean("applied"),
                                    dateTime(rs, "submitted_at"),
                                    dateTime(rs, "decided_at")));
                });
        Map<Long, Repayment> repayments = repayments(facilityId);
        Map<Long, List<ScheduleItem>> schedules = new HashMap<>();
        jdbc.sql("SELECT i.* FROM repayment_schedule_item i JOIN drawdown d ON d.id = i.drawdown_id"
                        + " WHERE d.facility_id = ? ORDER BY i.drawdown_id, i.installment_no")
                .param(facilityId)
                .query(rs -> {
                    long id = rs.getLong("id");
                    schedules
                            .computeIfAbsent(rs.getLong("drawdown_id"), k -> new ArrayList<>())
                            .add(new ScheduleItem(
                                    id,
                                    rs.getInt("installment_no"),
                                    rs.getObject("due_date", LocalDate.class),
                                    rs.getLong("principal"),
                                    rs.getLong("interest"),
                                    Optional.ofNullable(repayments.get(id))));
                });
        return rows.stream()
                .map(row -> new Drawdown(
                        row.id(),
                        row.terms(),
                        row.status(),
                        row.executedAt(),
                        contributions.getOrDefault(row.id(), new TreeMap<>()),
                        approvals.getOrDefault(row.id(), List.of()),
                        schedules.getOrDefault(row.id(), List.of())))
                .toList();
    }

    /** 入金を、返済予定表の行の ID ごとに読む。 */
    private Map<Long, Repayment> repayments(long facilityId) {
        record Row(long id, long itemId, LocalDate receivedOn, LocalDateTime recordedAt) {}
        List<Row> rows = jdbc.sql("SELECT r.* FROM repayment r JOIN repayment_schedule_item i ON i.id = r.schedule_item_id"
                        + " JOIN drawdown d ON d.id = i.drawdown_id WHERE d.facility_id = ?")
                .param(facilityId)
                .query((rs, n) -> new Row(
                        rs.getLong("id"),
                        rs.getLong("schedule_item_id"),
                        rs.getObject("received_on", LocalDate.class),
                        dateTime(rs, "recorded_at")))
                .list();
        Map<Long, SortedMap<OrganizationId, Long>> principal = new HashMap<>();
        Map<Long, SortedMap<OrganizationId, Long>> interest = new HashMap<>();
        jdbc.sql("SELECT x.* FROM repayment_distribution x JOIN repayment r ON r.id = x.repayment_id"
                        + " JOIN repayment_schedule_item i ON i.id = r.schedule_item_id"
                        + " JOIN drawdown d ON d.id = i.drawdown_id WHERE d.facility_id = ?")
                .param(facilityId)
                .query(rs -> {
                    long id = rs.getLong("repayment_id");
                    OrganizationId org = new OrganizationId(rs.getLong("organization_id"));
                    principal.computeIfAbsent(id, k -> new TreeMap<>()).put(org, rs.getLong("principal"));
                    interest.computeIfAbsent(id, k -> new TreeMap<>()).put(org, rs.getLong("interest"));
                });
        Map<Long, Repayment> byItem = new HashMap<>();
        for (Row row : rows) {
            byItem.put(
                    row.itemId(),
                    new Repayment(
                            row.id(),
                            row.receivedOn(),
                            row.recordedAt(),
                            new SharePie(principal.getOrDefault(row.id(), new TreeMap<>())),
                            new SharePie(interest.getOrDefault(row.id(), new TreeMap<>()))));
        }
        return byItem;
    }
}
