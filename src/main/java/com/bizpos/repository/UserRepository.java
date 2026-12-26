package com.bizpos.repository;

import com.bizpos.model.UserRow;
import com.bizpos.security.Permissions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public class UserRepository {

    private static final String SELECT = """
            SELECT u.id, u.full_name, u.email, u.password_hash, u.role, u.job_title, u.permissions, u.status,
                   u.approved_by, u.approved_at, u.rejected_by, u.rejected_at,
                   u.rejection_reason, u.last_login_at, u.created_at,
                   a.full_name AS approved_by_name, r.full_name AS rejected_by_name
            FROM users u
            LEFT JOIN users a ON a.id = u.approved_by
            LEFT JOIN users r ON r.id = u.rejected_by
            """;

    private static final RowMapper<UserRow> MAPPER = (rs, i) -> new UserRow(
            rs.getInt("id"),
            rs.getString("full_name"),
            rs.getString("email"),
            rs.getString("password_hash"),
            rs.getString("role"),
            rs.getString("job_title"),
            rs.getString("permissions"),
            rs.getString("status"),
            rs.getObject("approved_by", Integer.class),
            rs.getObject("approved_at", OffsetDateTime.class),
            rs.getObject("rejected_by", Integer.class),
            rs.getObject("rejected_at", OffsetDateTime.class),
            rs.getString("rejection_reason"),
            rs.getObject("last_login_at", OffsetDateTime.class),
            rs.getObject("created_at", OffsetDateTime.class),
            rs.getString("approved_by_name"),
            rs.getString("rejected_by_name"));

    private final JdbcTemplate jdbc;

    public UserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UserRow> findByEmail(String email) {
        return jdbc.query(SELECT + " WHERE LOWER(u.email) = LOWER(?)", MAPPER, email).stream().findFirst();
    }

    public Optional<UserRow> findById(int id) {
        return jdbc.query(SELECT + " WHERE u.id = ?", MAPPER, id).stream().findFirst();
    }

    /** Row lock used inside transactions. */
    public void lockById(int id) {
        jdbc.query("SELECT id FROM users WHERE id = ? FOR UPDATE", rs -> null, id);
    }

    public UserRow create(String fullName, String email, String passwordHash) {
        Integer id = jdbc.queryForObject(
                "INSERT INTO users (full_name, email, password_hash, status, role, permissions) "
                        + "VALUES (?, ?, ?, 'PENDING', NULL, ?) RETURNING id",
                Integer.class, fullName, email, passwordHash, Permissions.serialize(Permissions.STAFF_DEFAULTS));
        return findById(id).orElseThrow();
    }

    public List<UserRow> list(String status) {
        return jdbc.query(SELECT + """
                 WHERE (CAST(? AS TEXT) IS NULL OR u.status = CAST(? AS TEXT))
                 ORDER BY CASE u.status WHEN 'PENDING' THEN 0 WHEN 'ACTIVE' THEN 1 ELSE 2 END,
                          u.created_at DESC
                """, MAPPER, status, status);
    }

    public UserRow approve(int id, String role, int adminId) {
        jdbc.update("""
                UPDATE users
                SET status = 'ACTIVE', role = ?, approved_by = ?, approved_at = NOW(),
                    rejected_by = NULL, rejected_at = NULL, rejection_reason = NULL
                WHERE id = ?
                """, role, adminId, id);
        return findById(id).orElseThrow();
    }

    public UserRow reject(int id, int adminId, String reason) {
        jdbc.update("""
                UPDATE users
                SET status = 'REJECTED', role = NULL, rejected_by = ?, rejected_at = NOW(), rejection_reason = ?
                WHERE id = ?
                """, adminId, reason, id);
        return findById(id).orElseThrow();
    }

    /** Update job title, role and permissions. Only fields that are not null are changed. */
    public UserRow updateAccess(int id, String jobTitle, String role, String permissionsCsv) {
        List<String> sets = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (jobTitle != null) {
            sets.add("job_title = ?");
            params.add(jobTitle.isBlank() ? null : jobTitle.trim());
        }
        if (role != null) {
            sets.add("role = ?");
            params.add(role);
        }
        if (permissionsCsv != null) {
            sets.add("permissions = ?");
            params.add(permissionsCsv);
        }
        if (!sets.isEmpty()) {
            params.add(id);
            jdbc.update("UPDATE users SET " + String.join(", ", sets) + " WHERE id = ?", params.toArray());
        }
        return findById(id).orElseThrow();
    }

    public void updatePassword(int id, String passwordHash) {
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?", passwordHash, id);
    }

    public void touchLastLogin(int id) {
        jdbc.update("UPDATE users SET last_login_at = NOW() WHERE id = ?", id);
    }

    public int countByStatus(String status) {
        Integer total = jdbc.queryForObject("SELECT COUNT(*)::int FROM users WHERE status = ?", Integer.class, status);
        return total == null ? 0 : total;
    }
}
