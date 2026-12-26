package com.bizpos.service;

import com.bizpos.dto.ProductDtos.ProductRequest;
import com.bizpos.dto.ProductDtos.StockAdjustRequest;
import com.bizpos.model.ProductRow;
import com.bizpos.repository.ProductRepository;
import com.bizpos.security.AuthUser;
import com.bizpos.security.Permissions;
import com.bizpos.util.ApiException;
import com.bizpos.util.Maps;
import com.bizpos.util.Money;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
public class ProductService {

    private final ProductRepository products;
    private final AuditService audit;

    public ProductService(ProductRepository products, AuditService audit) {
        this.products = products;
        this.audit = audit;
    }

    private static boolean flag(String value) {
        return value != null && value.trim().equalsIgnoreCase("true");
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public Map<String, Object> listProducts(AuthUser user, String searchInput, String categoryInput,
                                            String lowStockInput, String includeInactiveInput) {
        String search = searchInput == null ? "" : searchInput.trim();
        if (search.length() > 100) search = search.substring(0, 100);
        String category = categoryInput == null ? "" : categoryInput.trim();
        boolean lowStockOnly = flag(lowStockInput);
        boolean includeInactive = ("Admin".equals(user.role()) || user.permissions().contains(Permissions.PRODUCTS_MANAGE))
                && flag(includeInactiveInput);

        List<Map<String, Object>> list = products.list(search, category, lowStockOnly, includeInactive)
                .stream().map(p -> Serializers.product(p, Serializers.viewer(user))).toList();
        return Maps.of("products", list, "categories", products.listCategories());
    }

    public Map<String, Object> getProduct(AuthUser user, int id) {
        ProductRow row = products.findById(id)
                .orElseThrow(() -> new ApiException(404, "Product not found.", "NOT_FOUND"));
        if (!row.isActive() && !"Admin".equals(user.role())
                && !user.permissions().contains(Permissions.PRODUCTS_MANAGE)) {
            throw new ApiException(404, "Product not found.", "NOT_FOUND");
        }
        return Maps.of("product", Serializers.product(row, Serializers.viewer(user)));
    }

    @Transactional
    public Map<String, Object> createProduct(int adminId, ProductRequest req, String ip) {
        boolean isMisc = Boolean.TRUE.equals(req.isMisc());
        String sku = req.skuOrId() == null ? "" : req.skuOrId().trim();
        String name = req.name() == null ? "" : req.name().trim();
        if (sku.isEmpty() || sku.length() > 64) {
            throw new ApiException(422, "SKU or ID must be 1 to 64 characters.", "VALIDATION_ERROR");
        }
        if (name.isEmpty() || name.length() > 160) {
            throw new ApiException(422, "Name must be 1 to 160 characters.", "VALIDATION_ERROR");
        }
        if (req.sellingPrice() == null) {
            throw new ApiException(422, "Selling price is required.", "VALIDATION_ERROR");
        }
        String category = req.category() == null || req.category().trim().isEmpty() ? "General" : req.category().trim();
        if (category.length() > 80) category = category.substring(0, 80);

        BigDecimal purchasePrice = Money.round2(req.purchasePrice() == null ? BigDecimal.ZERO : req.purchasePrice());
        BigDecimal sellingPrice = Money.round2(req.sellingPrice());
        int currentStock = isMisc ? 0 : (req.currentStock() == null ? 0 : req.currentStock());
        int minStock = isMisc ? 0 : (req.minStockThreshold() == null ? 0 : req.minStockThreshold());
        String supplier = blankToNull(req.supplier());

        if (products.findBySku(sku, null).isPresent()) {
            throw new ApiException(409, "An item with this SKU or ID already exists.", "SKU_TAKEN");
        }

        ProductRow created = products.create(sku, name, category, isMisc, purchasePrice, sellingPrice,
                currentStock, minStock, supplier, adminId);

        audit.log(new AuditService.Entry(adminId, "PRODUCT_CREATED", "products", String.valueOf(created.id()),
                null,
                Maps.of("sku_or_id", created.skuOrId(), "name", created.name(), "category", created.category(),
                        "is_misc", created.isMisc(), "purchase_price", Money.round2(created.purchasePrice()),
                        "selling_price", Money.round2(created.sellingPrice()), "current_stock", created.currentStock(),
                        "min_stock_threshold", created.minStockThreshold(), "supplier", created.supplier()),
                ip));

        return Maps.of("product", Serializers.product(created, "Admin"), "message", "Item created.");
    }

    @Transactional
    public Map<String, Object> updateProduct(int adminId, int id, ProductRequest req, String ip) {
        products.lockById(id);
        ProductRow current = products.findById(id)
                .orElseThrow(() -> new ApiException(404, "Product not found.", "NOT_FOUND"));

        Map<String, Object> changes = new LinkedHashMap<>();
        Map<String, Object> oldValues = new LinkedHashMap<>();

        if (req.skuOrId() != null) {
            String sku = req.skuOrId().trim();
            if (sku.isEmpty()) throw new ApiException(422, "SKU or ID must be 1 to 64 characters.", "VALIDATION_ERROR");
            if (!sku.equals(current.skuOrId())) {
                changes.put("sku_or_id", sku);
                oldValues.put("sku_or_id", current.skuOrId());
            }
        }
        if (req.name() != null) {
            String name = req.name().trim();
            if (name.isEmpty()) throw new ApiException(422, "Name must be 1 to 160 characters.", "VALIDATION_ERROR");
            if (!name.equals(current.name())) {
                changes.put("name", name);
                oldValues.put("name", current.name());
            }
        }
        if (req.category() != null) {
            String category = req.category().trim().isEmpty() ? "General" : req.category().trim();
            if (category.length() > 80) category = category.substring(0, 80);
            if (!category.equals(current.category())) {
                changes.put("category", category);
                oldValues.put("category", current.category());
            }
        }
        if (req.isMisc() != null) {
            boolean isMisc = req.isMisc();
            if (isMisc != current.isMisc()) {
                if (isMisc && current.currentStock() != 0) {
                    throw new ApiException(409,
                            "Set the stock to 0 (with a stock adjustment) before changing a stocked item into a non-stock service.",
                            "STOCK_NOT_ZERO");
                }
                changes.put("is_misc", isMisc);
                oldValues.put("is_misc", current.isMisc());
            }
        }
        if (req.purchasePrice() != null) {
            BigDecimal cost = Money.round2(req.purchasePrice());
            if (cost.compareTo(Money.round2(current.purchasePrice())) != 0) {
                changes.put("purchase_price", cost);
                oldValues.put("purchase_price", Money.round2(current.purchasePrice()));
            }
        }
        if (req.sellingPrice() != null) {
            BigDecimal price = Money.round2(req.sellingPrice());
            if (price.compareTo(Money.round2(current.sellingPrice())) != 0) {
                changes.put("selling_price", price);
                oldValues.put("selling_price", Money.round2(current.sellingPrice()));
            }
        }
        if (req.minStockThreshold() != null) {
            int minStock = req.minStockThreshold();
            if (minStock != current.minStockThreshold()) {
                changes.put("min_stock_threshold", minStock);
                oldValues.put("min_stock_threshold", current.minStockThreshold());
            }
        }
        if (req.supplier() != null) {
            String supplier = blankToNull(req.supplier());
            if (!Objects.equals(supplier, current.supplier())) {
                changes.put("supplier", supplier);
                oldValues.put("supplier", current.supplier());
            }
        }

        if (changes.isEmpty()) {
            throw new ApiException(400, "No changes were supplied.", "NO_CHANGES");
        }

        if (changes.containsKey("sku_or_id")) {
            String newSku = String.valueOf(changes.get("sku_or_id"));
            if (products.findBySku(newSku, id).isPresent()) {
                throw new ApiException(409, "An item with this SKU or ID already exists.", "SKU_TAKEN");
            }
        }

        products.update(id, changes);

        boolean priceChanged = changes.containsKey("purchase_price") || changes.containsKey("selling_price");
        if (priceChanged) {
            Map<String, Object> oldPrice = Maps.of("product", current.name());
            Map<String, Object> newPrice = Maps.of("product", changes.getOrDefault("name", current.name()));
            for (String key : List.of("purchase_price", "selling_price")) {
                if (changes.containsKey(key)) {
                    oldPrice.put(key, oldValues.get(key));
                    newPrice.put(key, changes.get(key));
                }
            }
            audit.log(new AuditService.Entry(adminId, "PRICE_CHANGED", "products", String.valueOf(id),
                    oldPrice, newPrice, ip));
        }

        Map<String, Object> oldOther = new LinkedHashMap<>();
        Map<String, Object> newOther = new LinkedHashMap<>();
        for (String key : changes.keySet()) {
            if ("purchase_price".equals(key) || "selling_price".equals(key)) continue;
            oldOther.put(key, oldValues.get(key));
            newOther.put(key, changes.get(key));
        }
        if (!newOther.isEmpty()) {
            audit.log(new AuditService.Entry(adminId, "PRODUCT_UPDATED", "products", String.valueOf(id),
                    oldOther, newOther, ip));
        }

        ProductRow updated = products.findById(id).orElseThrow();
        return Maps.of("product", Serializers.product(updated, "Admin"), "message", "Item updated.");
    }

    @Transactional
    public Map<String, Object> adjustStock(int adminId, int id, StockAdjustRequest req, String ip) {
        int newStock = req.newStock();
        String reason = req.reason() == null ? "" : req.reason().trim();
        if (reason.length() < 3) {
            throw new ApiException(422, "A reason of at least 3 characters is required for a stock adjustment.", "VALIDATION_ERROR");
        }

        products.lockById(id);
        ProductRow current = products.findById(id)
                .orElseThrow(() -> new ApiException(404, "Product not found.", "NOT_FOUND"));
        if (current.isMisc()) {
            throw new ApiException(400, "Stock is not tracked for services and misc items.", "STOCK_NOT_TRACKED");
        }
        int oldStock = current.currentStock();
        if (newStock == oldStock) {
            throw new ApiException(400, "Stock is already at this level.", "NO_CHANGES");
        }

        ProductRow updated = products.setStock(id, newStock);
        audit.log(new AuditService.Entry(adminId, "STOCK_ADJUSTED", "products", String.valueOf(id),
                Maps.of("product", current.name(), "sku_or_id", current.skuOrId(), "current_stock", oldStock),
                Maps.of("product", current.name(), "sku_or_id", current.skuOrId(), "current_stock", newStock, "reason", reason),
                ip));

        return Maps.of("product", Serializers.product(updated, "Admin"), "message", "Stock adjusted.");
    }

    @Transactional
    public Map<String, Object> deactivateProduct(int adminId, int id, String ip) {
        products.lockById(id);
        ProductRow current = products.findById(id)
                .orElseThrow(() -> new ApiException(404, "Product not found.", "NOT_FOUND"));
        if (!current.isActive()) {
            throw new ApiException(409, "This item is already inactive.", "ALREADY_INACTIVE");
        }

        ProductRow updated = products.setActive(id, false);
        audit.log(new AuditService.Entry(adminId, "PRODUCT_DEACTIVATED", "products", String.valueOf(id),
                Maps.of("name", current.name(), "sku_or_id", current.skuOrId(), "is_active", true),
                Maps.of("name", current.name(), "sku_or_id", current.skuOrId(), "is_active", false),
                ip));

        return Maps.of("product", Serializers.product(updated, "Admin"),
                "message", "Item deactivated. Its history is kept.");
    }

    @Transactional
    public Map<String, Object> activateProduct(int adminId, int id, String ip) {
        products.lockById(id);
        ProductRow current = products.findById(id)
                .orElseThrow(() -> new ApiException(404, "Product not found.", "NOT_FOUND"));
        if (current.isActive()) {
            throw new ApiException(409, "This item is already active.", "ALREADY_ACTIVE");
        }

        ProductRow updated = products.setActive(id, true);
        audit.log(new AuditService.Entry(adminId, "PRODUCT_ACTIVATED", "products", String.valueOf(id),
                Maps.of("name", current.name(), "sku_or_id", current.skuOrId(), "is_active", false),
                Maps.of("name", updated.name(), "sku_or_id", updated.skuOrId(), "is_active", true),
                ip));

        return Maps.of("product", Serializers.product(updated, "Admin"),
                "message", "Item activated.");
    }

    @SuppressWarnings("unused")
    private static String lower(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }
}
