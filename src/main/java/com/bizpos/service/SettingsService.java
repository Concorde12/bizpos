package com.bizpos.service;

import com.bizpos.config.AppProperties;
import com.bizpos.util.ApiException;
import com.bizpos.util.Maps;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Admin-managed business settings stored in the app_settings table. */
@Service
public class SettingsService {

    public record Currency(String code, String symbol, int decimals, String name) {
    }

    public static final List<Currency> CURRENCIES = List.of(
            new Currency("RWF", "FRW", 0, "Rwandan Franc"),
            new Currency("KES", "KSh", 2, "Kenyan Shilling"),
            new Currency("UGX", "USh", 0, "Ugandan Shilling"),
            new Currency("TZS", "TSh", 0, "Tanzanian Shilling"),
            new Currency("USD", "$", 2, "US Dollar"),
            new Currency("EUR", "\u20ac", 2, "Euro"),
            new Currency("GBP", "\u00a3", 2, "British Pound"),
            new Currency("GHS", "GH\u20b5", 2, "Ghanaian Cedi"),
            new Currency("NGN", "\u20a6", 2, "Nigerian Naira"),
            new Currency("ZAR", "R", 2, "South African Rand"));

    private static final Set<String> EDITABLE = Set.of(
            "business_name", "business_address", "business_phone", "business_email",
            "currency_code", "currency_symbol", "currency_decimals", "timezone",
            "receipt_footer", "low_stock_default", "shift_cash_control");

    private static final List<String> TIMEZONES = List.of(
            "Africa/Kigali", "Africa/Nairobi", "Africa/Kampala", "Africa/Dar_es_Salaam",
            "Africa/Lagos", "Africa/Accra", "Africa/Johannesburg", "UTC", "Europe/London", "America/New_York");

    private final JdbcTemplate jdbc;
    private final AppProperties props;
    private final AuditService audit;

    public SettingsService(JdbcTemplate jdbc, AppProperties props, AuditService audit) {
        this.jdbc = jdbc;
        this.props = props;
        this.audit = audit;
    }

    private static Map<String, String> defaults(AppProperties props) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("business_name", props.getBusinessName());
        map.put("business_address", "");
        map.put("business_phone", "");
        map.put("business_email", "");
        map.put("currency_code", "RWF");
        map.put("currency_symbol", "FRW");
        map.put("currency_decimals", "0");
        map.put("timezone", "Africa/Kigali");
        map.put("receipt_footer", "Thank you for your business.");
        map.put("low_stock_default", "5");
        map.put("shift_cash_control", "true");
        return map;
    }

    /** All settings with defaults applied for missing rows. */
    public Map<String, String> all() {
        Map<String, String> result = defaults(props);
        try {
            jdbc.query("SELECT key, value FROM app_settings", rs -> {
                String key = rs.getString("key");
                if (result.containsKey(key)) result.put(key, rs.getString("value") == null ? "" : rs.getString("value"));
            });
        } catch (Exception ignored) {
            // Table not created yet in very early startup; defaults are enough.
        }
        return result;
    }

    public String get(String key, String fallback) {
        String value = all().get(key);
        return value == null || value.isBlank() ? fallback : value;
    }

    public String businessName() {
        return get("business_name", props.getBusinessName());
    }

    public String timezone() {
        String tz = get("timezone", props.getTimezone());
        try {
            ZoneId.of(tz);
            return tz;
        } catch (Exception ex) {
            return props.getTimezone();
        }
    }

    public ZoneId zone() {
        return ZoneId.of(timezone());
    }

    public String currencyCode() {
        return get("currency_code", "RWF");
    }

    public String currencySymbol() {
        return get("currency_symbol", "FRW");
    }

    public int currencyDecimals() {
        try {
            return Integer.parseInt(get("currency_decimals", "0"));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    public boolean shiftCashControl() {
        return !"false".equalsIgnoreCase(get("shift_cash_control", "true"));
    }

    /** The public fields the frontend needs, also used by /api/config. */
    public Map<String, Object> publicConfig() {
        Map<String, String> s = all();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("app_name", "BizPOS");
        out.put("business_name", businessName());
        out.put("business_address", s.get("business_address"));
        out.put("business_phone", s.get("business_phone"));
        out.put("business_email", s.get("business_email"));
        out.put("currency", currencySymbol());
        out.put("currency_code", s.get("currency_code"));
        out.put("currency_symbol", s.get("currency_symbol"));
        out.put("currency_decimals", currencyDecimals());
        out.put("timezone", timezone());
        out.put("receipt_footer", s.get("receipt_footer"));
        out.put("shift_cash_control", shiftCashControl());
        return out;
    }

    /** Full settings payload for the Admin settings page. */
    public Map<String, Object> adminPayload() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("settings", all());
        List<Map<String, Object>> currencies = new ArrayList<>();
        for (Currency c : CURRENCIES) {
            currencies.add(Maps.of("code", c.code(), "symbol", c.symbol(),
                    "decimals", c.decimals(), "name", c.name()));
        }
        out.put("currencies", currencies);
        out.put("timezones", TIMEZONES);
        out.put("permissions", com.bizpos.security.Permissions.catalog());
        out.put("job_titles", List.of("Owner / Administrator", "Manager", "Supervisor",
                "Cashier", "Sales Assistant", "Accountant", "Stock Keeper"));
        return out;
    }

    @Transactional
    public Map<String, Object> update(int adminId, Map<String, Object> input, String ip) {
        if (input == null || input.isEmpty()) {
            throw new ApiException(422, "No settings were supplied.", "VALIDATION_ERROR");
        }
        Map<String, String> before = all();
        Map<String, String> clean = new LinkedHashMap<>();
        Map<String, String> oldValues = new LinkedHashMap<>();
        Map<String, String> newValues = new LinkedHashMap<>();

        for (Map.Entry<String, Object> entry : input.entrySet()) {
            String key = entry.getKey();
            if (!EDITABLE.contains(key)) {
                throw new ApiException(422, "Unknown setting: " + key, "INVALID_SETTING");
            }
            String value = entry.getValue() == null ? "" : String.valueOf(entry.getValue()).trim();
            clean.put(key, value);
        }

        if (clean.containsKey("business_name")) {
            String name = clean.get("business_name");
            if (name.isEmpty() || name.length() > 120) {
                throw new ApiException(422, "Business name must be 1 to 120 characters.", "VALIDATION_ERROR");
            }
        }
        if (clean.containsKey("business_email") && !clean.get("business_email").isEmpty()) {
            String email = clean.get("business_email");
            if (email.length() > 160 || !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                throw new ApiException(422, "Business email is not valid.", "VALIDATION_ERROR");
            }
        }
        if (clean.containsKey("business_phone") && clean.get("business_phone").length() > 40) {
            throw new ApiException(422, "Business phone must be 40 characters or less.", "VALIDATION_ERROR");
        }
        if (clean.containsKey("business_address") && clean.get("business_address").length() > 255) {
            throw new ApiException(422, "Business address must be 255 characters or less.", "VALIDATION_ERROR");
        }
        if (clean.containsKey("receipt_footer") && clean.get("receipt_footer").length() > 255) {
            throw new ApiException(422, "Receipt footer must be 255 characters or less.", "VALIDATION_ERROR");
        }
        if (clean.containsKey("low_stock_default")) {
            try {
                int v = Integer.parseInt(clean.get("low_stock_default"));
                if (v < 0 || v > 100000) throw new NumberFormatException();
                clean.put("low_stock_default", String.valueOf(v));
            } catch (NumberFormatException ex) {
                throw new ApiException(422, "Low stock default must be a whole number of 0 or more.", "VALIDATION_ERROR");
            }
        }
        if (clean.containsKey("shift_cash_control")) {
            String raw = clean.get("shift_cash_control").toLowerCase();
            if (!raw.equals("true") && !raw.equals("false")) {
                throw new ApiException(422, "Shift cash control must be true or false.", "VALIDATION_ERROR");
            }
            clean.put("shift_cash_control", raw);
        }
        if (clean.containsKey("currency_code")) {
            Currency found = null;
            for (Currency c : CURRENCIES) {
                if (c.code().equalsIgnoreCase(clean.get("currency_code"))) found = c;
            }
            if (found == null) {
                throw new ApiException(422, "Choose a supported currency.", "INVALID_CURRENCY");
            }
            clean.put("currency_code", found.code());
            clean.put("currency_symbol", found.symbol());
            clean.put("currency_decimals", String.valueOf(found.decimals()));
        }
        if (clean.containsKey("currency_symbol")) {
            String symbol = clean.get("currency_symbol");
            if (symbol.isEmpty() || symbol.length() > 8) {
                throw new ApiException(422, "Currency symbol must be 1 to 8 characters.", "VALIDATION_ERROR");
            }
        }
        if (clean.containsKey("currency_decimals")) {
            try {
                int d = Integer.parseInt(clean.get("currency_decimals"));
                if (d < 0 || d > 4) throw new NumberFormatException();
                clean.put("currency_decimals", String.valueOf(d));
            } catch (NumberFormatException ex) {
                throw new ApiException(422, "Currency decimals must be 0 to 4.", "VALIDATION_ERROR");
            }
        }
        if (clean.containsKey("timezone")) {
            String tz = clean.get("timezone");
            try {
                ZoneId.of(tz);
            } catch (DateTimeException ex) {
                throw new ApiException(422, "Timezone is not valid.", "INVALID_TIMEZONE");
            }
        }

        for (Map.Entry<String, String> entry : clean.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            String old = before.get(key);
            if (value.equals(old)) continue;
            jdbc.update("""
                    INSERT INTO app_settings (key, value, updated_by, updated_at)
                    VALUES (?, ?, ?, NOW())
                    ON CONFLICT (key) DO UPDATE
                    SET value = EXCLUDED.value, updated_by = EXCLUDED.updated_by, updated_at = NOW()
                    """, key, value, adminId);
            oldValues.put(key, old == null ? "" : old);
            newValues.put(key, value);
        }

        if (newValues.isEmpty()) {
            throw new ApiException(400, "No changes were supplied.", "NO_CHANGES");
        }

        audit.log(new AuditService.Entry(adminId, "SETTINGS_UPDATED", "app_settings", "settings",
                oldValues, newValues, ip));

        return Maps.of("settings", all(), "message", "Settings saved.");
    }
}
