package com.example.syndicateloan.organization.persistence;

import static com.example.syndicateloan.shared.domain.ErrorCode.ORGANIZATION_NAME_TAKEN;

import com.example.syndicateloan.organization.domain.Organization;
import com.example.syndicateloan.organization.domain.OrganizationKind;
import com.example.syndicateloan.shared.domain.DomainException;
import com.example.syndicateloan.shared.domain.OrganizationId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrganizationRepository {

    private final JdbcClient jdbc;

    public OrganizationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 組織名がすでにあれば何も書かず、ORGANIZATION_NAME_TAKEN で拒む(登録が並んでも同じ)。 */
    public void insert(Organization organization) {
        int inserted = jdbc.sql("INSERT INTO organization (id, name, kind) VALUES (?, ?, ?) ON CONFLICT (name) DO NOTHING")
                .params(organization.id().value(), organization.name(), organization.kind().name())
                .update();
        if (inserted == 0) {
            throw new DomainException(
                    ORGANIZATION_NAME_TAKEN, "組織名 " + organization.name() + " はすでに登録されている");
        }
    }

    public Optional<Organization> find(OrganizationId id) {
        return jdbc.sql("SELECT id, name, kind FROM organization WHERE id = ?")
                .param(id.value())
                .query(OrganizationRepository::map)
                .optional();
    }

    public List<Organization> findAll() {
        return jdbc.sql("SELECT id, name, kind FROM organization ORDER BY id")
                .query(OrganizationRepository::map)
                .list();
    }

    public Map<Long, String> names(Collection<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        jdbc.sql("SELECT id, name FROM organization WHERE id IN (:ids)")
                .param("ids", ids)
                .query(rs -> {
                    names.put(rs.getLong("id"), rs.getString("name"));
                });
        return names;
    }

    private static Organization map(ResultSet rs, int row) throws SQLException {
        return new Organization(
                new OrganizationId(rs.getLong("id")),
                rs.getString("name"),
                OrganizationKind.valueOf(rs.getString("kind")));
    }
}
