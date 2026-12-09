package com.example.syndicateloan.shared.persistence;

import com.example.syndicateloan.shared.domain.IdGenerator;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 新しい行の ID を、全テーブル共通の順序 entity_id_seq から出す。 */
@Component
public class JdbcIdGenerator implements IdGenerator {

    private final JdbcClient jdbc;

    public JdbcIdGenerator(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long next() {
        return jdbc.sql("SELECT nextval('entity_id_seq')").query(Long.class).single();
    }
}
