package com.bizpos.service;

import com.bizpos.repository.TransactionRepository;
import com.bizpos.security.AuthUser;
import com.bizpos.util.ApiException;
import com.bizpos.util.DateRange;
import com.bizpos.util.Maps;
import com.bizpos.util.Money;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Daily cash shift: money in hand at the start, expected cash from the ledger,
 * optional cash count at close, and the gap between counted and expected.
 * One shift per user per business day. No cost or profit data is returned.
 */
@Service
public class ShiftService {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999.99");

    private final JdbcTemplate jdbc;
    private final TransactionRepository transactions;
    private final SettingsService settings;
    private final AuditService audit;

    public ShiftService(JdbcTemplate jdbc, TransactionRepository transactions,
                        SettingsService settings, AuditService audit) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.settings = settings;
        this.audit = audit;
    }

    private Map<String, Object> find(int userId, String date) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM shifts WHERE user_id = ? AND business_date = CAST(? AS date)",
                userId, date);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static String iso(Object value) {
        if (value == null) return null;
        if (value instanceof Timestamp ts) return ts.toInstant().toString();
        if (value instanceof java.time.OffsetDateTime odt) return odt.toInstant().toString();
        if (value instanceof Instant instant) return instant.toString();
        return String.valueOf(value);
    }

    private static BigDecimal money(Object value) {
        return Money.round2(Money.toBig(value));
    }

    private static BigDecimal parseAmount(Object value, String label) {
        if (value == null) return null;
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) return null;
        BigDecimal amount;
        try {
            amount = new BigDecimal(text);
        } catch (NumberFormatException ex) {
            throw new ApiException(422, label + " must be a number.", "VALIDATION_ERROR");
        }
        if (amount.signum() < 0) {
            throw new ApiException(422, label + " cannot be negative.", "VALIDATION_ERROR");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new ApiException(422, label + " is too large.", "VALIDATION_ERROR");
        }
        return Money.round2(amount);
    }

    private static String cleanNote(Object value) {
        if (value == null) return null;
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) return null;
        return text.length() > 255 ? text.substring(0, 255) : text;
    }

    public Map<String, Object> today(AuthUser user) {
        String tz = settings.timezone();
        String date = DateRange.todayIn(settings.zone());
        return Maps.of("shift", payload(user, tz, date));
    }

    private Map<String, Object> payload(AuthUser user, String tz, String date) {
        Map<String, Object> row = find(user.id(), date);
        Map<String, Object> cashRow = transactions.cashTotals(user.id(), tz, date);

        BigDecimal cashSales = money(cashRow.get("cash_sales"));
        BigDecimal cashRefunds = money(cashRow.get("cash_refunds"));
        BigDecimal cashExpenses = money(cashRow.get("cash_expenses"));
        BigDecimal cashPurchases = money(cashRow.get("cash_purchases"));
        BigDecimal netCash = Money.round2(cashSales.subtract(cashRefunds).subtract(cashExpenses).subtract(cashPurchases));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", date);
        out.put("timezone", tz);
        out.put("user", Maps.of("id", user.id(), "full_name", user.fullName(), "role", user.role()));
        out.put("cash_control", settings.shiftCashControl());
        out.put("cash_sales", cashSales);
        out.put("cash_refunds", cashRefunds);
        out.put("cash_expenses", cashExpenses);
        out.put("cash_purchases", cashPurchases);
        out.put("cash_net", netCash);

        if (row == null) {
            out.put("status", null);
            out.put("opening_cash", null);
            out.put("expected_cash", null);
            out.put("counted_cash", null);
            out.put("difference", null);
            out.put("opened_note", null);
            out.put("closed_note", null);
            out.put("opened_at", null);
            out.put("closed_at", null);
            return out;
        }

        BigDecimal opening = money(row.get("opening_cash"));
        String status = String.valueOf(row.get("status"));
        BigDecimal expected;
        if ("CLOSED".equals(status) && row.get("expected_cash") != null) {
            expected = money(row.get("expected_cash"));
        } else {
            expected = Money.round2(opening.add(netCash));
        }
        out.put("status", status);
        out.put("opening_cash", opening);
        out.put("expected_cash", expected);
        out.put("counted_cash", row.get("counted_cash") == null ? null : money(row.get("counted_cash")));
        out.put("difference", row.get("difference") == null ? null : money(row.get("difference")));
        out.put("opened_note", row.get("opened_note"));
        out.put("closed_note", row.get("closed_note"));
        out.put("opened_at", iso(row.get("opened_at")));
        out.put("closed_at", iso(row.get("closed_at")));
        return out;
    }

    /** Start today's shift with the money in hand at the start of the day. */
    @Transactional
    public Map<String, Object> open(AuthUser user, Map<String, Object> body, String ip) {
        if (!settings.shiftCashControl()) {
            throw new ApiException(409, "Cash float tracking is turned off in Settings.", "SHIFT_CASH_DISABLED");
        }
        BigDecimal opening = parseAmount(body == null ? null : body.get("opening_cash"), "Money in hand");
        if (opening == null) {
            throw new ApiException(422, "Enter the money in hand at the start of the day.", "VALIDATION_ERROR");
        }
        String note = cleanNote(body == null ? null : body.get("note"));
        String tz = settings.timezone();
        String date = DateRange.todayIn(settings.zone());

        Map<String, Object> existing = find(user.id(), date);
        if (existing != null) {
            if ("OPEN".equals(String.valueOf(existing.get("status")))) {
                throw new ApiException(409, "Today's shift is already open.", "SHIFT_ALREADY_OPEN");
            }
            throw new ApiException(409, "Today's shift is already closed.", "SHIFT_ALREADY_CLOSED");
        }

        jdbc.update("""
                INSERT INTO shifts (user_id, business_date, opening_cash, opened_note)
                VALUES (?, CAST(? AS date), ?, ?)
                """, user.id(), date, opening, note);

        audit.log(new AuditService.Entry(user.id(), "SHIFT_OPENED", "shifts", date, null,
                Maps.of("opening_cash", opening, "note", note), ip));

        return Maps.of("shift", payload(user, tz, date), "message", "Shift opened.");
    }

    /**
     * Close today's shift. counted_cash may be empty: the system then fills the
     * expected cash and the gap is zero.
     */
    @Transactional
    public Map<String, Object> close(AuthUser user, Map<String, Object> body, String ip) {
        if (!settings.shiftCashControl()) {
            throw new ApiException(409, "Cash float tracking is turned off in Settings.", "SHIFT_CASH_DISABLED");
        }
        String tz = settings.timezone();
        String date = DateRange.todayIn(settings.zone());
        Map<String, Object> row = find(user.id(), date);
        if (row == null) {
            throw new ApiException(409, "Start the shift before you close it.", "SHIFT_NOT_OPEN");
        }
        if (!"OPEN".equals(String.valueOf(row.get("status")))) {
            throw new ApiException(409, "Today's shift is already closed.", "SHIFT_ALREADY_CLOSED");
        }

        Map<String, Object> cashRow = transactions.cashTotals(user.id(), tz, date);
        BigDecimal opening = money(row.get("opening_cash"));
        BigDecimal expected = Money.round2(opening
                .add(money(cashRow.get("cash_sales")))
                .subtract(money(cashRow.get("cash_refunds")))
                .subtract(money(cashRow.get("cash_expenses")))
                .subtract(money(cashRow.get("cash_purchases"))));

        BigDecimal counted = parseAmount(body == null ? null : body.get("counted_cash"), "Counted money");
        boolean systemFilled = counted == null;
        if (systemFilled) counted = expected;
        BigDecimal difference = Money.round2(counted.subtract(expected));
        String note = cleanNote(body == null ? null : body.get("note"));
        long id = ((Number) row.get("id")).longValue();

        jdbc.update("""
                UPDATE shifts
                SET expected_cash = ?, counted_cash = ?, difference = ?, closed_note = ?,
                    closed_at = NOW(), status = 'CLOSED'
                WHERE id = ?
                """, expected, counted, difference, note, id);

        audit.log(new AuditService.Entry(user.id(), "SHIFT_CLOSED", "shifts", date,
                Maps.of("status", "OPEN", "opening_cash", opening),
                Maps.of("status", "CLOSED", "expected_cash", expected, "counted_cash", counted,
                        "difference", difference, "system_filled", systemFilled, "note", note),
                ip));

        return Maps.of("shift", payload(user, tz, date), "message", "Shift closed.");
    }
}
