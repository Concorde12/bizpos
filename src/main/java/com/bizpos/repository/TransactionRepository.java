package com.bizpos.repository;

import com.bizpos.model.TransactionRow;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class TransactionRepository {

    private static final String SELECT_BASE = """
            SELECT t.id, t.group_id, t.created_at, t.type, t.category,
                   t.item_or_service_name, t.quantity, t.unit_price, t.unit_cost_snapshot,
                   t.total_amount, t.payment_method, t.reference_note,
                   t.created_by, t.product_id, t.refund_of_id,
                   t.is_voided, t.voided_by, t.voided_at, t.void_reason,
                   cu.full_name AS created_by_name,
                   vu.full_name AS voided_by_name,
                   (SELECT COALESCE(SUM(r.quantity), 0)::int
                      FROM transactions r
                     WHERE r.refund_of_id = t.id AND r.is_voided = FALSE) AS refunded_quantity
            FROM transactions t
            JOIN users cu ON cu.id = t.created_by
            LEFT JOIN users vu ON vu.id = t.voided_by
            """;

    private static final RowMapper<TransactionRow> MAPPER = (rs, i) -> new TransactionRow(
            rs.getLong("id"),
            rs.getString("group_id"),
            rs.getObject("created_at", OffsetDateTime.class),
            rs.getString("type"),
            rs.getString("category"),
            rs.getString("item_or_service_name"),
            rs.getInt("quantity"),
            rs.getBigDecimal("unit_price"),
            rs.getBigDecimal("unit_cost_snapshot"),
            rs.getBigDecimal("total_amount"),
            rs.getString("payment_method"),
            rs.getString("reference_note"),
            rs.getInt("created_by"),
            rs.getString("created_by_name"),
            rs.getObject("product_id", Integer.class),
            rs.getObject("refund_of_id", Long.class),
            rs.getBoolean("is_voided"),
            rs.getObject("voided_by", Integer.class),
            rs.getObject("voided_at", OffsetDateTime.class),
            rs.getString("void_reason"),
            rs.getString("voided_by_name"),
            rs.getInt("refunded_quantity"));

    /** Data for one new ledger row. */
    public record TxInsert(
            String groupId,
            String type,
            String category,
            String itemOrServiceName,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal unitCostSnapshot,
            BigDecimal totalAmount,
            String paymentMethod,
            String referenceNote,
            int createdBy,
            Integer productId,
            Long refundOfId) {
    }

    /** Ledger filters. All values are bound as SQL parameters. */
    public static class TxFilter {
        public String type;
        public String paymentMethod;
        public String category;
        public String status; // "active" | "voided"
        public String tz;
        public String from;
        public String to;
        public String search;
        public Integer createdBy;
        public List<String> months; // optional YYYY-MM list
        public int page = 1;
        public int limit = 25;
    }

    private record Where(String clause, List<Object> params) {
    }

    private final JdbcTemplate jdbc;

    public TransactionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    public Optional<TransactionRow> findById(long id) {
        return jdbc.query(SELECT_BASE + " WHERE t.id = ?", MAPPER, id).stream().findFirst();
    }

    public Optional<TransactionRow> findByIdForUpdate(long id) {
        return jdbc.query(SELECT_BASE + " WHERE t.id = ? FOR UPDATE OF t", MAPPER, id).stream().findFirst();
    }

    public TransactionRow insert(TxInsert tx) {
        Long id = jdbc.queryForObject("""
                INSERT INTO transactions
                  (group_id, type, category, item_or_service_name, quantity, unit_price,
                   unit_cost_snapshot, total_amount, payment_method, reference_note,
                   created_by, product_id, refund_of_id)
                VALUES (CAST(? AS uuid), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, Long.class,
                tx.groupId(), tx.type(), tx.category(), tx.itemOrServiceName(), tx.quantity(),
                tx.unitPrice(), tx.unitCostSnapshot(), tx.totalAmount(), tx.paymentMethod(),
                tx.referenceNote(), tx.createdBy(), tx.productId(), tx.refundOfId());
        return findById(id).orElseThrow();
    }

    private Where buildWhere(TxFilter f) {
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        if (f.type != null) {
            where.add("t.type = ?");
            params.add(f.type);
        }
        if (f.paymentMethod != null) {
            where.add("t.payment_method = ?");
            params.add(f.paymentMethod);
        }
        if (f.category != null && !f.category.isBlank()) {
            where.add("t.category = ?");
            params.add(f.category.trim());
        }
        if (f.createdBy != null) {
            where.add("t.created_by = ?");
            params.add(f.createdBy);
        }
        if ("voided".equals(f.status)) where.add("t.is_voided = TRUE");
        if ("active".equals(f.status)) where.add("t.is_voided = FALSE");

        if (f.tz != null && f.from != null && f.to != null) {
            where.add("(t.created_at AT TIME ZONE ?)::date BETWEEN CAST(? AS date) AND CAST(? AS date)");
            params.add(f.tz);
            params.add(f.from);
            params.add(f.to);
        } else if (f.tz != null && f.from != null) {
            where.add("(t.created_at AT TIME ZONE ?)::date >= CAST(? AS date)");
            params.add(f.tz);
            params.add(f.from);
        } else if (f.tz != null && f.to != null) {
            where.add("(t.created_at AT TIME ZONE ?)::date <= CAST(? AS date)");
            params.add(f.tz);
            params.add(f.to);
        }

        if (f.months != null && !f.months.isEmpty()) {
            StringBuilder in = new StringBuilder();
            List<Object> monthParams = new ArrayList<>();
            for (String month : f.months) {
                if (in.length() > 0) in.append(", ");
                in.append("CAST(? AS text)");
                monthParams.add(month);
            }
            where.add("to_char((t.created_at AT TIME ZONE ?)::date, 'YYYY-MM') IN (" + in + ")");
            params.add(f.tz == null ? "UTC" : f.tz);
            params.addAll(monthParams);
        }

        if (f.search != null && !f.search.isBlank()) {
            String like = "%" + escapeLike(f.search.trim()) + "%";
            where.add("(t.item_or_service_name ILIKE ? OR COALESCE(t.reference_note, '') ILIKE ? OR t.category ILIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }

        String clause = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        return new Where(clause, params);
    }

    public int count(TxFilter f) {
        Where w = buildWhere(f);
        Integer total = jdbc.queryForObject(
                "SELECT COUNT(*)::int FROM transactions t" + w.clause(), Integer.class, w.params().toArray());
        return total == null ? 0 : total;
    }

    public List<TransactionRow> list(TxFilter f) {
        Where w = buildWhere(f);
        List<Object> params = new ArrayList<>(w.params());
        params.add(f.limit);
        params.add((f.page - 1) * f.limit);
        return jdbc.query(
                SELECT_BASE + w.clause() + " ORDER BY t.created_at DESC, t.id DESC LIMIT ? OFFSET ?",
                MAPPER, params.toArray());
    }

    public int sumRefundedQty(long originalId) {
        Integer total = jdbc.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0)::int FROM transactions WHERE refund_of_id = ? AND is_voided = FALSE",
                Integer.class, originalId);
        return total == null ? 0 : total;
    }

    public TransactionRow voidTransaction(long id, int adminId, String reason) {
        jdbc.update("""
                UPDATE transactions
                SET is_voided = TRUE, voided_by = ?, voided_at = NOW(), void_reason = ?
                WHERE id = ?
                """, adminId, reason, id);
        return findById(id).orElseThrow();
    }

    public List<Map<String, Object>> shiftTotals(int userId, String tz, String date) {
        return jdbc.queryForList("""
                SELECT type, payment_method, COUNT(*)::int AS tx_count,
                       COALESCE(SUM(total_amount), 0) AS amount
                FROM transactions
                WHERE created_by = ?
                  AND is_voided = FALSE
                  AND (created_at AT TIME ZONE ?)::date = CAST(? AS date)
                GROUP BY type, payment_method
                """, userId, tz, date);
    }

    /** Cash-only movements for one user on one business day (for the shift float and close). */
    public Map<String, Object> cashTotals(int userId, String tz, String date) {
        return jdbc.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN type = 'SALE' THEN total_amount ELSE 0 END), 0) AS cash_sales,
                       COALESCE(SUM(CASE WHEN type = 'REFUND' THEN total_amount ELSE 0 END), 0) AS cash_refunds,
                       COALESCE(SUM(CASE WHEN type = 'EXPENSE' THEN total_amount ELSE 0 END), 0) AS cash_expenses,
                       COALESCE(SUM(CASE WHEN type = 'PURCHASE' THEN total_amount ELSE 0 END), 0) AS cash_purchases
                FROM transactions
                WHERE created_by = ?
                  AND is_voided = FALSE
                  AND payment_method = 'Cash'
                  AND (created_at AT TIME ZONE ?)::date = CAST(? AS date)
                """, userId, tz, date);
    }
}
