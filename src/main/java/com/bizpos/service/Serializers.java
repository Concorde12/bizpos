package com.bizpos.service;

import com.bizpos.model.ProductRow;
import com.bizpos.model.TransactionRow;
import com.bizpos.model.UserRow;
import com.bizpos.security.AuthUser;
import com.bizpos.security.Permissions;
import com.bizpos.util.Money;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Role-aware API output.
 * Staff responses NEVER contain purchase_price, supplier, margin, stock value,
 * unit_cost_snapshot, total_cost or profit.
 */
public final class Serializers {

    private Serializers() {
    }

    /**
     * Viewer level for cost, margin and profit fields.
     * "Admin" hides nothing. A Staff account sees these fields only when the
     * Admin gave it a permission that needs them (reports, products, purchases, ledger).
     */
    public static String viewer(AuthUser user) {
        if (user == null) return "Staff";
        if ("Admin".equals(user.role())) return "Admin";
        java.util.Set<String> p = user.permissions();
        if (p != null && (p.contains(Permissions.REPORTS_VIEW) || p.contains(Permissions.PRODUCTS_MANAGE)
                || p.contains(Permissions.PURCHASES_CREATE) || p.contains(Permissions.TRANSACTIONS_VOID))) {
            return "Admin";
        }
        return "Staff";
    }

    private static String iso(OffsetDateTime time) {
        return time == null ? null : time.toInstant().toString();
    }

    public static Map<String, Object> product(ProductRow row, String role) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (row == null) return out;
        boolean isMisc = row.isMisc();

        out.put("id", row.id());
        out.put("sku_or_id", row.skuOrId());
        out.put("name", row.name());
        out.put("category", row.category());
        out.put("is_misc", isMisc);
        out.put("selling_price", Money.round2(row.sellingPrice()));
        out.put("current_stock", isMisc ? null : row.currentStock());
        out.put("min_stock_threshold", isMisc ? 0 : row.minStockThreshold());
        out.put("low_stock", !isMisc && row.isActive() && row.currentStock() <= row.minStockThreshold());
        out.put("is_active", row.isActive());
        out.put("created_at", iso(row.createdAt()));
        out.put("updated_at", iso(row.updatedAt()));

        if ("Admin".equals(role)) {
            BigDecimal cost = Money.round2(row.purchasePrice());
            BigDecimal price = row.sellingPrice() == null ? BigDecimal.ZERO : row.sellingPrice();
            out.put("purchase_price", cost);
            out.put("supplier", row.supplier());
            out.put("margin_percent", Money.percent(price.subtract(cost), price));
            out.put("stock_value", isMisc ? Money.round2(BigDecimal.ZERO)
                    : Money.round2(cost.multiply(BigDecimal.valueOf(row.currentStock()))));
            out.put("created_by", row.createdBy());
        }
        return out;
    }

    public static Map<String, Object> transaction(TransactionRow row, String role) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (row == null) return out;

        int qty = row.quantity();
        BigDecimal total = Money.round2(row.totalAmount());

        out.put("id", row.id());
        out.put("group_id", row.groupId());
        out.put("created_at", iso(row.createdAt()));
        out.put("type", row.type());
        out.put("category", row.category());
        out.put("item_or_service_name", row.itemOrServiceName());
        out.put("quantity", qty);
        out.put("unit_price", Money.round2(row.unitPrice()));
        out.put("total_amount", total);
        out.put("payment_method", row.paymentMethod());
        out.put("reference_note", row.referenceNote());
        out.put("created_by", row.createdBy());
        out.put("created_by_name", row.createdByName());
        out.put("product_id", row.productId());
        out.put("refund_of_id", row.refundOfId());
        out.put("refunded_quantity", row.refundedQuantity());
        out.put("is_voided", row.isVoided());
        out.put("voided_at", iso(row.voidedAt()));
        out.put("void_reason", row.voidReason());
        out.put("voided_by_name", row.voidedByName());

        if ("Admin".equals(role)) {
            BigDecimal unitCost = Money.round2(row.unitCostSnapshot());
            BigDecimal totalCost = Money.round2(unitCost.multiply(BigDecimal.valueOf(qty)));
            BigDecimal profit = null;
            if ("SALE".equals(row.type())) profit = Money.round2(total.subtract(totalCost));
            else if ("REFUND".equals(row.type())) profit = Money.round2(totalCost.subtract(total));
            out.put("unit_cost_snapshot", unitCost);
            out.put("total_cost", totalCost);
            out.put("profit", profit);
        }
        return out;
    }

    public static Map<String, Object> user(UserRow row) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (row == null) return out;
        out.put("id", row.id());
        out.put("full_name", row.fullName());
        out.put("email", row.email());
        out.put("role", row.role());
        out.put("job_title", row.jobTitle());
        out.put("permissions", Permissions.effective(row.role(), row.permissions()));
        out.put("status", row.status());
        out.put("approved_by_name", row.approvedByName());
        out.put("approved_at", iso(row.approvedAt()));
        out.put("rejected_by_name", row.rejectedByName());
        out.put("rejected_at", iso(row.rejectedAt()));
        out.put("rejection_reason", row.rejectionReason());
        out.put("last_login_at", iso(row.lastLoginAt()));
        out.put("created_at", iso(row.createdAt()));
        return out;
    }
}
