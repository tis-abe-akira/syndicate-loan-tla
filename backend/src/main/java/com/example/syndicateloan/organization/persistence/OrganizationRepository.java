package com.example.syndicateloan.organization.persistence;

import com.example.syndicateloan.organization.domain.Organization;
import com.example.syndicateloan.organization.domain.OrganizationKind;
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

    public void insert(Organization organization) {
        jdbc.sql("INSERT INTO organization (id, name, kind) VALUES (?, ?, ?)")
                .params(organization.id().value(), organization.name(), organization.kind().name())
                .update();
    }

    public boolean existsByName(String name) {
        return jdbc.sql("SELECT count(*) FROM organization WHERE name = ?")
                        .param(name)
                        .query(Long.class)
                        .single()
                > 0;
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
