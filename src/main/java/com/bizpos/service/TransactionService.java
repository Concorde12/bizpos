package com.bizpos.service;

import com.bizpos.config.AppProperties;
import com.bizpos.dto.TransactionDtos.ExpenseRequest;
import com.bizpos.dto.TransactionDtos.PurchaseRequest;
import com.bizpos.dto.TransactionDtos.RefundRequest;
import com.bizpos.dto.TransactionDtos.SaleItem;
import com.bizpos.dto.TransactionDtos.SaleRequest;
import com.bizpos.model.ProductRow;
import com.bizpos.model.TransactionRow;
import com.bizpos.repository.ProductRepository;
import com.bizpos.repository.TransactionRepository;
import com.bizpos.repository.TransactionRepository.TxFilter;
import com.bizpos.repository.TransactionRepository.TxInsert;
import com.bizpos.security.AuthUser;
import com.bizpos.security.Permissions;
import com.bizpos.util.ApiException;
import com.bizpos.util.DateRange;
import com.bizpos.util.Maps;
import com.bizpos.util.Money;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class TransactionService {

    public static final Set<String> PAYMENT_METHODS = Set.of("Cash", "Mobile Money", "Bank/Card");
    public static final Set<String> TYPES = Set.of("SALE", "PURCHASE", "EXPENSE", "REFUND");

    private final TransactionRepository transactions;
    private final ProductRepository products;
    private final AuditService audit;
    private final AppProperties props;
    private final SettingsService settings;

    public TransactionService(TransactionRepository transactions, ProductRepository products,
                              AuditService audit, AppProperties props, SettingsService settings) {
        this.transactions = transactions;
        this.products = products;
        this.audit = audit;
        this.props = props;
        this.settings = settings;
    }

    private static class SaleAcc {
        int quantity;
        BigDecimal unitPrice;
    }

    private String normalizePaymentMethod(String value) {
        if (value == null || !PAYMENT_METHODS.contains(value)) {
            throw new ApiException(422, "Payment method must be Cash, Mobile Money, or Bank/Card.", "VALIDATION_ERROR");
        }
        return value;
    }

    private String cleanNote(String value, int maxLength) {
        if (value == null) return null;
        String text = value.trim();
        if (text.length() > maxLength) text = text.substring(0, maxLength);
        return text.isEmpty() ? null : text;
    }

    private String requireText(String value, String label, int minLength, int maxLength) {
        String text = value == null ? "" : value.trim();
        if (text.length() < minLength || text.length() > maxLength) {
            throw new ApiException(422, label + " must be " + minLength + " to " + maxLength + " characters.", "VALIDATION_ERROR");
        }
        return text;
    }

    /**
     * Record a sale (one or more line items) atomically:
     * stock decrement + ledger rows + audit log all commit together.
     */
    @Transactional
    public Map<String, Object> createSale(AuthUser user, SaleRequest req, String ip) {
        String paymentMethod = normalizePaymentMethod(req.paymentMethod());
        String referenceNote = cleanNote(req.referenceNote(), 500);

        // Validate, merge duplicate products, and sort by product id for a stable lock order
        TreeMap<Integer, SaleAcc> merged = new TreeMap<>();
        for (SaleItem raw : req.items()) {
            int productId = raw.productId();
            int quantity = raw.quantity();
            if (quantity <= 0 || quantity > 100000) {
                throw new ApiException(422, "Each sale quantity must be a whole number of 1 or more.", "VALIDATION_ERROR");
            }
            BigDecimal priceOverride = null;
            if (raw.unitPrice() != null) {
                if (!"Admin".equals(user.role())) {
                    throw new ApiException(403, "Only an Admin can change the price of an item.", "PRICE_OVERRIDE_FORBIDDEN");
                }
                priceOverride = Money.round2(raw.unitPrice());
            }
            SaleAcc acc = merged.computeIfAbsent(productId, k -> new SaleAcc());
            acc.quantity += quantity;
            if (priceOverride != null) acc.unitPrice = priceOverride;
        }

        String groupId = UUID.randomUUID().toString();
        List<Map<String, Object>> lowStockAlerts = new ArrayList<>();
        List<TransactionRow> createdRows = new ArrayList<>();
        List<Map<String, Object>> auditItems = new ArrayList<>();
        BigDecimal grandTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (Map.Entry<Integer, SaleAcc> entry : merged.entrySet()) {
            int productId = entry.getKey();
            SaleAcc acc = entry.getValue();

            products.lockById(productId);
            ProductRow product = products.findById(productId)
                    .orElseThrow(() -> new ApiException(404, "Item #" + productId + " was not found.", "PRODUCT_NOT_FOUND"));
            if (!product.isActive()) {
                throw new ApiException(409, "\"" + product.name() + "\" is no longer available for sale.", "PRODUCT_INACTIVE");
            }

            BigDecimal unitPrice = acc.unitPrice != null ? acc.unitPrice : Money.round2(product.sellingPrice());

            if (!product.isMisc()) {
                int stockBefore = product.currentStock();
                if (acc.quantity > stockBefore && !props.isAllowNegativeStock()) {
                    throw new ApiException(409,
                            "Not enough stock for \"" + product.name() + "\". Available: " + stockBefore + ".",
                            "INSUFFICIENT_STOCK");
                }
                ProductRow updated = products.adjustStock(productId, -acc.quantity);
                if (updated.currentStock() <= updated.minStockThreshold()) {
                    lowStockAlerts.add(Maps.of(
                            "product_id", updated.id(),
                            "name", updated.name(),
                            "current_stock", updated.currentStock(),
                            "min_stock_threshold", updated.minStockThreshold()));
                }
            }

            BigDecimal total = Money.round2(unitPrice.multiply(BigDecimal.valueOf(acc.quantity)));
            grandTotal = Money.round2(grandTotal.add(total));

            TransactionRow row = transactions.insert(new TxInsert(
                    groupId, "SALE", product.category(), product.name(), acc.quantity, unitPrice,
                    Money.round2(product.purchasePrice()), total, paymentMethod, referenceNote,
                    user.id(), productId, null));
            createdRows.add(row);
            auditItems.add(Maps.of(
                    "product_id", productId,
                    "name", product.name(),
                    "quantity", acc.quantity,
                    "unit_price", unitPrice,
                    "total_amount", total));
        }

        audit.log(new AuditService.Entry(user.id(), "SALE_CREATED", "transactions", groupId, null,
                Maps.of("group_id", groupId, "payment_method", paymentMethod, "total_amount", grandTotal,
                        "items", auditItems, "reference_note", referenceNote),
                ip));

        List<Map<String, Object>> txMaps = createdRows.stream()
                .map(r -> Serializers.transaction(r, Serializers.viewer(user))).toList();
        int itemCount = createdRows.stream().mapToInt(TransactionRow::quantity).sum();

        Map<String, Object> receipt = Maps.of(
                "group_id", groupId,
                "total_amount", grandTotal,
                "item_count", itemCount,
                "payment_method", paymentMethod,
                "reference_note", referenceNote,
                "cashier", user.fullName(),
                "created_at", createdRows.get(0).createdAt().toInstant().toString());

        return Maps.of("transactions", txMaps, "receipt", receipt, "low_stock_alerts", lowStockAlerts);
    }

    /** Admin: record a stock purchase. Increases stock and updates the weighted unit cost. */
    @Transactional
    public Map<String, Object> createPurchase(int adminId, PurchaseRequest req, String ip) {
        int productId = req.productId();
        int quantity = req.quantity();
        BigDecimal cost = Money.round2(req.unitCost());
        if (cost.signum() <= 0) {
            throw new ApiException(422, "Unit cost must be a number greater than 0.", "VALIDATION_ERROR");
        }
        String paymentMethod = normalizePaymentMethod(req.paymentMethod());
        String referenceNote = cleanNote(req.referenceNote(), 500);

        products.lockById(productId);
        ProductRow product = products.findById(productId)
                .orElseThrow(() -> new ApiException(404, "Product not found.", "NOT_FOUND"));
        if (!product.isActive()) {
            throw new ApiException(409, "This item is inactive and cannot receive a purchase.", "PRODUCT_INACTIVE");
        }

        int oldStock = product.currentStock();
        BigDecimal oldCost = Money.round2(product.purchasePrice());
        BigDecimal newCost;
        Integer newStock = null;

        if (product.isMisc()) {
            // Services / misc items are not stocked. The latest cost becomes the unit cost.
            newCost = cost;
            products.setCost(productId, newCost);
        } else {
            newStock = oldStock + quantity;
            if (oldStock > 0) {
                BigDecimal oldValue = oldCost.multiply(BigDecimal.valueOf(oldStock));
                BigDecimal addedValue = cost.multiply(BigDecimal.valueOf(quantity));
                newCost = oldValue.add(addedValue)
                        .divide(BigDecimal.valueOf((long) oldStock + quantity), 2, RoundingMode.HALF_UP);
            } else {
                newCost = cost;
            }
            products.setCostAndStock(productId, newCost, quantity);
        }

        BigDecimal total = Money.round2(cost.multiply(BigDecimal.valueOf(quantity)));
        TransactionRow row = transactions.insert(new TxInsert(
                null, "PURCHASE", product.category(), product.name(), quantity, cost, cost, total,
                paymentMethod, referenceNote, adminId, productId, null));

        audit.log(new AuditService.Entry(adminId, "PURCHASE_CREATED", "transactions", String.valueOf(row.id()),
                Maps.of("product_id", productId, "name", product.name(),
                        "current_stock", product.isMisc() ? null : oldStock,
                        "purchase_price", oldCost),
                Maps.of("transaction_id", row.id(), "product_id", productId, "quantity", quantity,
                        "unit_cost", cost, "total_amount", total,
                        "current_stock", newStock, "purchase_price", newCost),
                ip));

        ProductRow updated = products.findById(productId).orElseThrow();
        Map<String, Object> productView = Maps.of(
                "id", updated.id(),
                "name", updated.name(),
                "current_stock", updated.isMisc() ? null : updated.currentStock(),
                "purchase_price", Money.round2(updated.purchasePrice()));

        return Maps.of(
                "transaction", Serializers.transaction(row, "Admin"),
                "product", productView,
                "message", "Purchase recorded. Stock and unit cost are updated.");
    }

    /** Staff and Admin: log a basic operating expense. */
    @Transactional
    public Map<String, Object> createExpense(AuthUser user, ExpenseRequest req, String ip) {
        String paymentMethod = normalizePaymentMethod(req.paymentMethod());
        String category = requireText(req.category(), "Expense category", 2, 80);
        String description = requireText(req.description(), "Expense description", 2, 160);
        BigDecimal amount = Money.round2(req.totalAmount());
        if (amount.signum() <= 0) {
            throw new ApiException(422, "Expense amount must be a number greater than 0.", "VALIDATION_ERROR");
        }
        String referenceNote = cleanNote(req.referenceNote(), 500);

        TransactionRow row = transactions.insert(new TxInsert(
                null, "EXPENSE", category, description, 1, amount,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), amount, paymentMethod, referenceNote,
                user.id(), null, null));

        audit.log(new AuditService.Entry(user.id(), "EXPENSE_CREATED", "transactions", String.valueOf(row.id()),
                null,
                Maps.of("category", category, "description", description, "total_amount", amount,
                        "payment_method", paymentMethod, "reference_note", referenceNote),
                ip));

        return Maps.of("transaction", Serializers.transaction(row, Serializers.viewer(user)), "message", "Expense recorded.");
    }

    /** Admin only: refund (part of) a SALE. Restocks tracked items. */
    @Transactional
    public Map<String, Object> createRefund(int adminId, RefundRequest req, String ip) {
        long originalId = req.transactionId();
        int quantity = req.quantity();
        String reason = cleanNote(req.reason(), 500);

        TransactionRow original = transactions.findByIdForUpdate(originalId)
                .orElseThrow(() -> new ApiException(404, "Sale transaction not found.", "NOT_FOUND"));
        if (!"SALE".equals(original.type())) {
            throw new ApiException(400, "Only SALE transactions can be refunded.", "NOT_REFUNDABLE");
        }
        if (original.isVoided()) {
            throw new ApiException(409, "This sale is voided. A voided sale cannot be refunded.", "ALREADY_VOIDED");
        }

        int refundedSoFar = transactions.sumRefundedQty(originalId);
        int remaining = original.quantity() - refundedSoFar;
        if (remaining <= 0) {
            throw new ApiException(409, "This sale is already fully refunded.", "ALREADY_REFUNDED");
        }
        if (quantity > remaining) {
            throw new ApiException(409, "Refund quantity cannot be more than " + remaining + ".", "REFUND_EXCEEDS_SALE");
        }

        boolean restocked = false;
        if (original.productId() != null) {
            products.lockById(original.productId());
            ProductRow product = products.findById(original.productId()).orElse(null);
            if (product != null && !product.isMisc()) {
                products.adjustStock(product.id(), quantity);
                restocked = true;
            }
        }

        BigDecimal total = Money.round2(original.unitPrice().multiply(BigDecimal.valueOf(quantity)));
        String note = reason != null ? reason : "Refund for transaction #" + original.id();
        TransactionRow row = transactions.insert(new TxInsert(
                UUID.randomUUID().toString(), "REFUND", original.category(), original.itemOrServiceName(),
                quantity, Money.round2(original.unitPrice()), Money.round2(original.unitCostSnapshot()),
                total, original.paymentMethod(), note, adminId, original.productId(), original.id()));

        audit.log(new AuditService.Entry(adminId, "REFUND_CREATED", "transactions", String.valueOf(row.id()),
                Maps.of("original_transaction_id", original.id(),
                        "refunded_quantity_before", refundedSoFar,
                        "remaining_refundable", remaining),
                Maps.of("refund_id", row.id(), "original_transaction_id", original.id(),
                        "quantity", quantity, "total_amount", total,
                        "reason", reason, "restocked", restocked),
                ip));

        return Maps.of("transaction", Serializers.transaction(row, "Admin"), "message", "Refund recorded.");
    }

    /** Admin only: void a transaction (soft delete). Never removes the row. */
    @Transactional
    public Map<String, Object> voidTransaction(int adminId, long id, String reasonInput, String ip) {
        String reason = requireText(reasonInput, "Void reason", 3, 500);

        TransactionRow row = transactions.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(404, "Transaction not found.", "NOT_FOUND"));
        if (row.isVoided()) {
            throw new ApiException(409, "This transaction is already voided.", "ALREADY_VOIDED");
        }
        if ("SALE".equals(row.type()) && transactions.sumRefundedQty(id) > 0) {
            throw new ApiException(409, "This sale has refunds. Void the refunds first, then void the sale.", "HAS_REFUNDS");
        }

        Map<String, Object> stockReversal = null;
        if (row.productId() != null) {
            products.lockById(row.productId());
            ProductRow product = products.findById(row.productId()).orElse(null);
            if (product != null && !product.isMisc()) {
                int qty = row.quantity();
                if ("SALE".equals(row.type())) {
                    ProductRow updated = products.adjustStock(product.id(), qty);
                    stockReversal = Maps.of("product_id", product.id(), "change", qty, "current_stock", updated.currentStock());
                } else if ("REFUND".equals(row.type()) || "PURCHASE".equals(row.type())) {
                    int current = product.currentStock();
                    if (current < qty && !props.isAllowNegativeStock()) {
                        throw new ApiException(409,
                                "Cannot void this " + row.type().toLowerCase() + ": only " + current + " unit(s) of \""
                                        + product.name() + "\" are in stock, and the reversal needs " + qty + ".",
                                "INSUFFICIENT_STOCK_FOR_REVERSAL");
                    }
                    ProductRow updated = products.adjustStock(product.id(), -qty);
                    stockReversal = Maps.of("product_id", product.id(), "change", -qty, "current_stock", updated.currentStock());
                }
            }
        }

        TransactionRow updatedRow = transactions.voidTransaction(id, adminId, reason);

        audit.log(new AuditService.Entry(adminId, "TRANSACTION_VOIDED", "transactions", String.valueOf(id),
                Maps.of("type", row.type(), "item_or_service_name", row.itemOrServiceName(),
                        "quantity", row.quantity(), "total_amount", Money.round2(row.totalAmount()),
                        "is_voided", false),
                Maps.of("is_voided", true, "void_reason", reason, "stock_reversal", stockReversal),
                ip));

        return Maps.of("transaction", Serializers.transaction(updatedRow, "Admin"),
                "message", "Transaction voided. The record is kept for audit.");
    }

    /**
     * List ledger rows.
     * Admin: all rows with filters and paging.
     * Staff: only their own rows for today (current shift).
     */
    public Map<String, Object> listTransactions(AuthUser user, String pageInput, String limitInput,
                                                String typeInput, String paymentMethodInput, String statusInput,
                                                String fromInput, String toInput, String searchInput,
                                                String monthsInput) {
        String tz = settings.timezone();
        int page = Math.max(1, parseInt(pageInput, 1));
        int limit = Math.min(Math.max(1, parseInt(limitInput, 25)), 100);

        boolean fullLedger = "Admin".equals(user.role())
                || user.permissions().contains(Permissions.REPORTS_VIEW)
                || user.permissions().contains(Permissions.TRANSACTIONS_VOID)
                || user.permissions().contains(Permissions.PURCHASES_CREATE);
        if (!fullLedger) {
            String today = DateRange.todayIn(settings.zone());
            TxFilter filter = new TxFilter();
            filter.createdBy = user.id();
            filter.tz = tz;
            filter.from = today;
            filter.to = today;
            filter.page = page;
            filter.limit = Math.min(limit, 100);
            int total = transactions.count(filter);
            List<Map<String, Object>> list = transactions.list(filter).stream()
                    .map(r -> Serializers.transaction(r, "Staff")).toList();
            return Maps.of("transactions", list, "pagination",
                    Maps.of("page", page, "limit", filter.limit, "total", total,
                            "total_pages", Math.max(1, (int) Math.ceil(total / (double) filter.limit))));
        }

        String type = typeInput == null ? "" : typeInput.trim().toUpperCase();
        if (!type.isEmpty() && !TYPES.contains(type)) {
            throw new ApiException(422, "Type must be SALE, PURCHASE, EXPENSE, or REFUND.", "INVALID_TYPE");
        }
        String paymentMethod = paymentMethodInput == null ? "" : paymentMethodInput.trim();
        if (!paymentMethod.isEmpty() && !PAYMENT_METHODS.contains(paymentMethod)) {
            throw new ApiException(422, "Payment method must be Cash, Mobile Money, or Bank/Card.", "INVALID_PAYMENT_METHOD");
        }
        String status = statusInput == null ? "" : statusInput.trim();
        if (!status.equals("active") && !status.equals("voided")) status = "";

        String from = fromInput == null ? "" : fromInput.trim();
        String to = toInput == null ? "" : toInput.trim();
        if (!from.isEmpty()) from = DateRange.parseDate(from, "From date").toString();
        if (!to.isEmpty()) to = DateRange.parseDate(to, "To date").toString();
        if (!from.isEmpty() && !to.isEmpty() && from.compareTo(to) > 0) {
            throw new ApiException(422, "The \"from\" date must be on or before the \"to\" date.", "INVALID_RANGE");
        }

        String search = searchInput == null ? "" : searchInput.trim();
        if (search.length() > 100) search = search.substring(0, 100);

        TxFilter filter = new TxFilter();
        filter.type = type.isEmpty() ? null : type;
        filter.paymentMethod = paymentMethod.isEmpty() ? null : paymentMethod;
        filter.status = status.isEmpty() ? null : status;
        filter.from = from.isEmpty() ? null : from;
        filter.to = to.isEmpty() ? null : to;
        filter.search = search.isEmpty() ? null : search;
        filter.months = monthsInput == null || monthsInput.isBlank() ? null : DateRange.parseMonths(monthsInput);
        filter.tz = tz;
        filter.page = page;
        filter.limit = limit;

        int total = transactions.count(filter);
        List<Map<String, Object>> list = transactions.list(filter).stream()
                .map(r -> Serializers.transaction(r, Serializers.viewer(user))).toList();
        return Maps.of("transactions", list, "pagination",
                Maps.of("page", page, "limit", limit, "total", total,
                        "total_pages", Math.max(1, (int) Math.ceil(total / (double) limit))));
    }

    public Map<String, Object> getTransaction(AuthUser user, long id) {
        TransactionRow row = transactions.findById(id)
                .orElseThrow(() -> new ApiException(404, "Transaction not found.", "NOT_FOUND"));
        boolean fullLedger = "Admin".equals(user.role())
                || user.permissions().contains(Permissions.REPORTS_VIEW)
                || user.permissions().contains(Permissions.TRANSACTIONS_VOID)
                || user.permissions().contains(Permissions.PURCHASES_CREATE);
        if (!fullLedger && row.createdBy() != user.id()) {
            throw new ApiException(403, "You can only view your own transactions.", "FORBIDDEN");
        }
        return Maps.of("transaction", Serializers.transaction(row, Serializers.viewer(user)));
    }

    private static int parseInt(String value, int fallback) {
        if (value == null || value.isBlank()) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    @SuppressWarnings("unused")
    private static LocalDate unusedDateHelper() {
        return null;
    }

    @SuppressWarnings("unused")
    private static Instant unusedInstantHelper() {
        return null;
    }
}
