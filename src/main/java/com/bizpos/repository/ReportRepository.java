package com.bizpos.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Aggregate queries for financial reports.
 * Every query ignores voided rows and filters on the date range in the business timezone.
 */
@Repository
public class ReportRepository {

    private final JdbcTemplate jdbc;

    public ReportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Date filter after "t.is_voided = FALSE".
     * With months: only rows whose business day is in one of the YYYY-MM months.
     * Without months: rows between from and to (inclusive).
     */
    private static String dateClause(List<Object> params, String tz, String from, String to, List<String> months) {
        if (months != null && !months.isEmpty()) {
            StringBuilder in = new StringBuilder();
            for (int i = 0; i < months.size(); i++) {
                if (i > 0) in.append(", ");
                in.append("CAST(? AS text)");
                params.add(months.get(i));
            }
            params.add(0, tz);
            return " AND to_char((t.created_at AT TIME ZONE ?)::date, 'YYYY-MM') IN (" + in + ")";
        }
        params.add(tz);
        params.add(from);
        params.add(to);
        return " AND (t.created_at AT TIME ZONE ?)::date BETWEEN CAST(? AS date) AND CAST(? AS date)";
    }

    public List<Map<String, Object>> totals(String tz, String from, String to, List<String> months) {
        List<Object> params = new ArrayList<>();
        String clause = dateClause(params, tz, from, to, months);
        return jdbc.queryForList("""
                SELECT t.type, COUNT(*)::int AS tx_count,
                       COALESCE(SUM(t.quantity), 0)::int AS units,
                       COALESCE(SUM(t.total_amount), 0) AS amount,
                       COALESCE(SUM(t.unit_cost_snapshot * t.quantity), 0) AS cost
                FROM transactions t
                WHERE t.is_voided = FALSE""" + clause + " GROUP BY t.type", params.toArray());
    }

    public List<Map<String, Object>> byCategory(String tz, String from, String to, List<String> months) {
        List<Object> params = new ArrayList<>();
        String clause = dateClause(params, tz, from, to, months);
        return jdbc.queryForList("""
                SELECT t.category,
                       COALESCE(SUM(CASE WHEN t.type = 'SALE' THEN t.total_amount ELSE 0 END), 0) AS sales,
                       COALESCE(SUM(CASE WHEN t.type = 'REFUND' THEN t.total_amount ELSE 0 END), 0) AS refunds,
                       COALESCE(SUM(CASE WHEN t.type = 'PURCHASE' THEN t.total_amount ELSE 0 END), 0) AS purchases,
                       COALESCE(SUM(CASE WHEN t.type = 'EXPENSE' THEN t.total_amount ELSE 0 END), 0) AS expenses,
                       COALESCE(SUM(CASE WHEN t.type = 'SALE' THEN t.unit_cost_snapshot * t.quantity
                                         WHEN t.type = 'REFUND' THEN -(t.unit_cost_snapshot * t.quantity)
                                         ELSE 0 END), 0) AS cogs
                FROM transactions t
                WHERE t.is_voided = FALSE""" + clause + " GROUP BY t.category ORDER BY sales DESC, t.category ASC", params.toArray());
    }

    public List<Map<String, Object>> byPaymentMethod(String tz, String from, String to, List<String> months) {
        List<Object> params = new ArrayList<>();
        String clause = dateClause(params, tz, from, to, months);
        return jdbc.queryForList("""
                SELECT t.payment_method,
                       COALESCE(SUM(CASE WHEN t.type = 'SALE' THEN t.total_amount ELSE 0 END), 0) AS sales,
                       COALESCE(SUM(CASE WHEN t.type = 'REFUND' THEN t.total_amount ELSE 0 END), 0) AS refunds,
                       COALESCE(SUM(CASE WHEN t.type = 'PURCHASE' THEN t.total_amount ELSE 0 END), 0) AS purchases,
                       COALESCE(SUM(CASE WHEN t.type = 'EXPENSE' THEN t.total_amount ELSE 0 END), 0) AS expenses
                FROM transactions t
                WHERE t.is_voided = FALSE""" + clause + " GROUP BY t.payment_method ORDER BY sales DESC, t.payment_method ASC", params.toArray());
    }

    public List<Map<String, Object>> daily(String tz, String from, String to, List<String> months) {
        List<Object> params = new ArrayList<>();
        params.add(tz);
        String clause = dateClause(params, tz, from, to, months);
        return jdbc.queryForList("""
                SELECT to_char((t.created_at AT TIME ZONE ?)::date, 'YYYY-MM-DD') AS day,
                       COALESCE(SUM(CASE WHEN t.type = 'SALE' THEN t.total_amount ELSE 0 END), 0) AS sales,
                       COALESCE(SUM(CASE WHEN t.type = 'REFUND' THEN t.total_amount ELSE 0 END), 0) AS refunds,
                       COALESCE(SUM(CASE WHEN t.type = 'PURCHASE' THEN t.total_amount ELSE 0 END), 0) AS purchases,
                       COALESCE(SUM(CASE WHEN t.type = 'EXPENSE' THEN t.total_amount ELSE 0 END), 0) AS expenses
                FROM transactions t
                WHERE t.is_voided = FALSE""" + clause + """
                GROUP BY day
                ORDER BY day ASC
                """, params.toArray());
    }
}
