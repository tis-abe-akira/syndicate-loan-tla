package com.example.syndicateloan.shared.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;

/** 行の読み取りの小さな補助。NULL になりうる列を Java の値にする。 */
public final class Sql {

    private Sql() {}

    /** NULL なら 0(未回答の拠出額・応諾額のように、ドメインが 0 で表す列)。 */
    public static long longOrZero(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? 0 : value;
    }

    /** 0 なら NULL(ドメインの 0 を、DB では NULL で持つ列)。 */
    public static Long zeroAsNull(long value) {
        return value == 0 ? null : value;
    }

    public static LocalDateTime dateTime(ResultSet rs, String column) throws SQLException {
        Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toLocalDateTime();
    }
}
