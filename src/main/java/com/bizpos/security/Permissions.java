package com.bizpos.security;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The permission catalog used by role-based access control (RBAC). */
public final class Permissions {

    private Permissions() {
    }

    public static final String SALES_CREATE = "sales.create";
    public static final String PRODUCTS_VIEW = "products.view";
    public static final String EXPENSES_CREATE = "expenses.create";
    public static final String SHIFT_VIEW = "shift.view";
    public static final String PRODUCTS_MANAGE = "products.manage";
    public static final String PURCHASES_CREATE = "purchases.create";
    public static final String TRANSACTIONS_VOID = "transactions.void";
    public static final String REPORTS_VIEW = "reports.view";
    public static final String USERS_MANAGE = "users.manage";
    public static final String CATEGORIES_MANAGE = "categories.manage";
    public static final String SETTINGS_MANAGE = "settings.manage";
    public static final String AUDIT_VIEW = "audit.view";

    /** Default permissions given to a new Staff account. */
    public static final List<String> STAFF_DEFAULTS = List.of(
            SALES_CREATE, PRODUCTS_VIEW, EXPENSES_CREATE, SHIFT_VIEW);

    /** Every permission. The Admin role always has all of them. */
    public static final List<String> ALL = List.of(
            SALES_CREATE, PRODUCTS_VIEW, EXPENSES_CREATE, SHIFT_VIEW,
            PRODUCTS_MANAGE, PURCHASES_CREATE, TRANSACTIONS_VOID, REPORTS_VIEW,
            USERS_MANAGE, CATEGORIES_MANAGE, SETTINGS_MANAGE, AUDIT_VIEW);

    private static final Set<String> ALL_SET = Set.copyOf(ALL);

    public static boolean isKnown(String permission) {
        return ALL_SET.contains(permission);
    }

    /** Friendly list for the settings/UI. */
    public static List<Map<String, Object>> catalog() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put(SALES_CREATE, "Record sales (Point of Sale)");
        labels.put(PRODUCTS_VIEW, "View product prices and stock");
        labels.put(EXPENSES_CREATE, "Log operating expenses");
        labels.put(SHIFT_VIEW, "View own daily shift summary");
        labels.put(PRODUCTS_MANAGE, "Add and edit products and stock");
        labels.put(PURCHASES_CREATE, "Record stock purchases");
        labels.put(TRANSACTIONS_VOID, "Refund and void transactions");
        labels.put(REPORTS_VIEW, "View financial reports and export CSV");
        labels.put(USERS_MANAGE, "Manage users, titles and permissions");
        labels.put(CATEGORIES_MANAGE, "Manage product categories");
        labels.put(SETTINGS_MANAGE, "Change business settings");
        labels.put(AUDIT_VIEW, "View the audit log");
        return labels.entrySet().stream()
                .map(e -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("key", e.getKey());
                    item.put("label", e.getValue());
                    return item;
                })
                .toList();
    }

    /** Friendly key/label pairs for the permissions a user holds, in catalog order. */
    public static List<Map<String, Object>> details(java.util.Collection<String> granted) {
        Set<String> held = granted == null ? Set.of() : Set.copyOf(granted);
        return catalog().stream().filter(item -> held.contains(String.valueOf(item.get("key")))).toList();
    }

    public static List<String> parse(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return java.util.Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(ALL_SET::contains)
                .distinct()
                .toList();
    }

    public static String serialize(java.util.Collection<String> permissions) {
        return String.join(",", permissions);
    }

    /** The effective permissions for a user. Admin always has every permission. */
    public static List<String> effective(String role, String storedCsv) {
        if ("Admin".equals(role)) return ALL;
        return parse(storedCsv);
    }
}
