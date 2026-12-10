package com.example.syndicateloan.deal.persistence;

import static com.example.syndicateloan.shared.persistence.Sql.dateTime;
import static com.example.syndicateloan.shared.persistence.Sql.longOrZero;
import static com.example.syndicateloan.shared.persistence.Sql.zeroAsNull;

import com.example.syndicateloan.deal.domain.Deal;
import com.example.syndicateloan.deal.domain.DealStatus;
import com.example.syndicateloan.deal.domain.Facility;
import com.example.syndicateloan.deal.domain.FacilityStatus;
import com.example.syndicateloan.deal.domain.FormationApproval;
import com.example.syndicateloan.deal.domain.FormationApprovalStatus;
import com.example.syndicateloan.deal.domain.Participant;
import com.example.syndicateloan.deal.domain.ParticipantRole;
import com.example.syndicateloan.deal.domain.ParticipationStatus;
import com.example.syndicateloan.shared.domain.DomainException;
import com.example.syndicateloan.shared.domain.ErrorCode;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.shared.domain.SharePie;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * 融資案件の集約を読み書きする。書くときは、根(deal)の version で楽観的排他制御をし(BR-30)、子の行は読んだときの
 * 集約との差分だけを書く。取下げ・謝絶ではファシリティと持分の行を消す(Inv_TerminatedDealIsClean)。
 */
@Repository
public class DealRepository {

    private final JdbcClient jdbc;

    public DealRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Deal> find(long dealId) {
        record Row(long id, long borrower, long lead, String purpose, String currency, String status, int version) {}
        return jdbc.sql("SELECT * FROM deal WHERE id = ?")
                .param(dealId)
                .query((rs, n) -> new Row(
                        rs.getLong("id"),
                        rs.getLong("borrower_organization_id"),
                        rs.getLong("lead_organization_id"),
                        rs.getString("purpose"),
                        rs.getString("currency"),
                        rs.getString("status"),
                        rs.getInt("version")))
                .optional()
                .map(row -> new Deal(
                        row.id(),
                        new OrganizationId(row.borrower()),
                        new OrganizationId(row.lead()),
                        row.purpose(),
                        row.currency(),
                        DealStatus.valueOf(row.status()),
                        row.version(),
                        new TreeMap<>(participants(dealId)),
                        facility(dealId),
                        approvals(dealId)));
    }

    public List<Long> findAllIds() {
        return jdbc.sql("SELECT id FROM deal ORDER BY id").query(Long.class).list();
    }

    public void insert(Deal deal) {
        jdbc.sql("INSERT INTO deal (id, borrower_organization_id, lead_organization_id, purpose, currency, status, version)"
                        + " VALUES (?, ?, ?, ?, ?, ?, 0)")
                .params(
                        deal.id(),
                        deal.borrower().value(),
                        deal.lead().value(),
                        deal.purpose(),
                        deal.currency(),
                        deal.status().name())
                .update();
        deal.participants().values().forEach(p -> upsertParticipant(deal.id(), p));
    }

    /**
     * 操作の後の集約を書く。before は読んだときの集約で、その version が DB の version と違えば、別の操作が先に
     * 書いたので何も書かずに {@link ErrorCode#CONCURRENT_UPDATE} で拒む。
     */
    public void update(Deal before, Deal after) {
        int updated = jdbc.sql("UPDATE deal SET status = ?, version = version + 1 WHERE id = ? AND version = ?")
                .params(after.status().name(), after.id(), before.version())
                .update();
        if (updated == 0) {
            throw new DomainException(ErrorCode.CONCURRENT_UPDATE, "融資案件 " + after.id() + " は別の操作で変わった。読み直してやり直す");
        }
        after.participants().forEach((org, p) -> {
            if (!p.equals(before.participants().get(org))) {
                upsertParticipant(after.id(), p);
            }
        });
        syncFacility(after.id(), before.facility(), after.facility());
        Map<Long, FormationApproval> old =
                before.approvals().stream().collect(Collectors.toMap(FormationApproval::id, Function.identity()));
        for (FormationApproval a : after.approvals()) {
            FormationApproval previous = old.get(a.id());
            if (previous == null) {
                jdbc.sql("INSERT INTO formation_approval (id, deal_id, status, submitted_at, decided_at) VALUES (?, ?, ?, ?, ?)")
                        .params(a.id(), after.id(), a.status().name(), a.submittedAt(), a.decidedAt())
                        .update();
            } else if (!previous.equals(a)) {
                jdbc.sql("UPDATE formation_approval SET status = ?, decided_at = ? WHERE id = ?")
                        .params(a.status().name(), a.decidedAt(), a.id())
                        .update();
            }
        }
    }

    private void syncFacility(long dealId, Optional<Facility> before, Optional<Facility> after) {
        if (before.equals(after)) {
            return;
        }
        if (before.isPresent() && after.isEmpty()) {
            jdbc.sql("DELETE FROM facility_share WHERE facility_id = ?").param(before.get().id()).update();
            jdbc.sql("DELETE FROM facility WHERE id = ?").param(before.get().id()).update();
            return;
        }
        Facility f = after.orElseThrow();
        if (before.isEmpty()) {
            jdbc.sql("INSERT INTO facility (id, deal_id, start_date, end_date, status, version) VALUES (?, ?, ?, ?, ?, 0)")
                    .params(f.id(), dealId, f.startDate(), f.endDate(), f.status().name())
                    .update();
        } else {
            jdbc.sql("UPDATE facility SET start_date = ?, end_date = ?, status = ? WHERE id = ?")
                    .params(f.startDate(), f.endDate(), f.status().name(), f.id())
                    .update();
        }
        if (before.isEmpty() || !before.get().shares().equals(f.shares())) {
            jdbc.sql("DELETE FROM facility_share WHERE facility_id = ?").param(f.id()).update();
            f.shares().amounts().forEach((org, amount) -> jdbc.sql(
                            "INSERT INTO facility_share (facility_id, organization_id, amount) VALUES (?, ?, ?)")
                    .params(f.id(), org.value(), amount)
                    .update());
        }
    }

    private void upsertParticipant(long dealId, Participant p) {
        jdbc.sql("INSERT INTO deal_participant (deal_id, organization_id, role, status, commitment_amount)"
                        + " VALUES (?, ?, ?, ?, ?)"
                        + " ON CONFLICT (deal_id, organization_id)"
                        + " DO UPDATE SET role = EXCLUDED.role, status = EXCLUDED.status,"
                        + " commitment_amount = EXCLUDED.commitment_amount")
                .params(
                        dealId,
                        p.organizationId().value(),
                        p.role().name(),
                        p.status().name(),
                        zeroAsNull(p.commitmentAmount()))
                .update();
    }

    private Map<OrganizationId, Participant> participants(long dealId) {
        return jdbc.sql("SELECT * FROM deal_participant WHERE deal_id = ?")
                .param(dealId)
                .query((rs, n) -> new Participant(
                        new OrganizationId(rs.getLong("organization_id")),
                        ParticipantRole.valueOf(rs.getString("role")),
                        ParticipationStatus.valueOf(rs.getString("status")),
                        longOrZero(rs, "commitment_amount")))
                .list()
                .stream()
                .collect(Collectors.toMap(Participant::organizationId, Function.identity()));
    }

    private Optional<Facility> facility(long dealId) {
        record Row(long id, java.time.LocalDate start, java.time.LocalDate end, String status) {}
        return jdbc.sql("SELECT id, start_date, end_date, status FROM facility WHERE deal_id = ?")
                .param(dealId)
                .query((rs, n) -> new Row(
                        rs.getLong("id"),
                        rs.getObject("start_date", java.time.LocalDate.class),
                        rs.getObject("end_date", java.time.LocalDate.class),
                        rs.getString("status")))
                .optional()
                .map(row -> new Facility(
                        row.id(), row.start(), row.end(), FacilityStatus.valueOf(row.status()), shares(row.id())));
    }

    private SharePie shares(long facilityId) {
        Map<OrganizationId, Long> amounts = new TreeMap<>();
        jdbc.sql("SELECT organization_id, amount FROM facility_share WHERE facility_id = ?")
                .param(facilityId)
                .query(rs -> {
                    amounts.put(new OrganizationId(rs.getLong("organization_id")), rs.getLong("amount"));
                });
        return SharePie.of(amounts);
    }

    private List<FormationApproval> approvals(long dealId) {
        return jdbc.sql("SELECT * FROM formation_approval WHERE deal_id = ? ORDER BY id")
                .param(dealId)
                .query((rs, n) -> new FormationApproval(
                        rs.getLong("id"),
                        FormationApprovalStatus.valueOf(rs.getString("status")),
                        dateTime(rs, "submitted_at"),
                        dateTime(rs, "decided_at")))
                .list();
    }
}
