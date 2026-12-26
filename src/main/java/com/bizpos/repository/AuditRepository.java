package com.bizpos.repository;

import com.bizpos.model.AuditRow;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/** Append-only audit log access. There is no update or delete method. */
@Repository
public class AuditRepository {

    private static final RowMapper<AuditRow> MAPPER = (rs, i) -> new AuditRow(
            rs.getLong("id"),
            rs.getObject("user_id", Integer.class),
            rs.getString("user_name"),
            rs.getString("user_email"),
            rs.getString("action"),
            rs.getString("target_table"),
            rs.getString("target_id"),
            rs.getString("old_value"),
            rs.getString("new_value"),
            rs.getString("ip_address"),
            rs.getObject("created_at", OffsetDateTime.class));

    public record AuditPage(List<AuditRow> rows, int total) {
    }

    private final JdbcTemplate jdbc;

    public AuditRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long insert(Integer userId, String action, String targetTable, String targetId,
                       String oldJson, String newJson, String ipAddress) {
        Long id = jdbc.queryForObject("""
                INSERT INTO audit_logs (user_id, action, target_table, target_id, old_value, new_value, ip_address)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?)
                RETURNING id
                """, Long.class, userId, action, targetTable, targetId, oldJson, newJson, ipAddress);
        return id == null ? 0 : id;
    }

    public AuditPage list(String from, String to, String action, Integer userId, String tz, int page, int limit) {
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        if (from != null && !from.isBlank()) {
            where.add("(a.created_at AT TIME ZONE ?)::date >= CAST(? AS date)");
            params.add(tz);
            params.add(from);
        }
        if (to != null && !to.isBlank()) {
            where.add("(a.created_at AT TIME ZONE ?)::date <= CAST(? AS date)");
            params.add(tz);
            params.add(to);
        }
        if (action != null && !action.isBlank()) {
            where.add("a.action = ?");
            params.add(action);
        }
        if (userId != null) {
            where.add("a.user_id = ?");
            params.add(userId);
        }
        String clause = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);

        Integer total = jdbc.queryForObject("SELECT COUNT(*)::int FROM audit_logs a" + clause, Integer.class, params.toArray());

        List<Object> dataParams = new ArrayList<>(params);
        dataParams.add(limit);
        dataParams.add((page - 1) * limit);
        List<AuditRow> rows = jdbc.query("""
                SELECT a.id, a.user_id, u.full_name AS user_name, u.email AS user_email,
                       a.action, a.target_table, a.target_id, a.old_value, a.new_value,
                       a.ip_address, a.created_at
                FROM audit_logs a
                LEFT JOIN users u ON u.id = a.user_id
                """ + clause + " ORDER BY a.created_at DESC, a.id DESC LIMIT ? OFFSET ?", MAPPER, dataParams.toArray());

        return new AuditPage(rows, total == null ? 0 : total);
    }
}
