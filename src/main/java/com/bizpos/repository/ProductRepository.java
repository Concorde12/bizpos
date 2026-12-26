package com.bizpos.repository;

import com.bizpos.model.ProductRow;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Repository
public class ProductRepository {

    private static final String COLS = "id, sku_or_id, name, category, is_misc, purchase_price, selling_price, "
            + "current_stock, min_stock_threshold, supplier, is_active, created_by, created_at, updated_at";

    private static final Set<String> UPDATABLE = Set.of(
            "sku_or_id", "name", "category", "is_misc", "purchase_price", "selling_price",
            "min_stock_threshold", "supplier");

    private static final RowMapper<ProductRow> MAPPER = (rs, i) -> new ProductRow(
            rs.getInt("id"),
            rs.getString("sku_or_id"),
            rs.getString("name"),
            rs.getString("category"),
            rs.getBoolean("is_misc"),
            rs.getBigDecimal("purchase_price"),
            rs.getBigDecimal("selling_price"),
            rs.getInt("current_stock"),
            rs.getInt("min_stock_threshold"),
            rs.getString("supplier"),
            rs.getBoolean("is_active"),
            rs.getObject("created_by", Integer.class),
            rs.getObject("created_at", OffsetDateTime.class),
            rs.getObject("updated_at", OffsetDateTime.class));

    private final JdbcTemplate jdbc;

    public ProductRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    public List<ProductRow> list(String search, String category, boolean lowStockOnly, boolean includeInactive) {
        StringBuilder sql = new StringBuilder("SELECT " + COLS + " FROM products");
        List<Object> params = new ArrayList<>();
        List<String> where = new ArrayList<>();

        if (!includeInactive) where.add("is_active = TRUE");
        if (search != null && !search.isBlank()) {
            String like = "%" + escapeLike(search.trim()) + "%";
            where.add("(name ILIKE ? OR sku_or_id ILIKE ?)");
            params.add(like);
            params.add(like);
        }
        if (category != null && !category.isBlank()) {
            where.add("category = ?");
            params.add(category.trim());
        }
        if (lowStockOnly) {
            where.add("is_misc = FALSE AND is_active = TRUE AND current_stock <= min_stock_threshold");
        }
        if (!where.isEmpty()) sql.append(" WHERE ").append(String.join(" AND ", where));
        sql.append(" ORDER BY is_active DESC, name ASC");
        return jdbc.query(sql.toString(), MAPPER, params.toArray());
    }

    public List<String> listCategories() {
        return jdbc.queryForList(
                "SELECT name FROM categories WHERE is_active = TRUE "
                        + "UNION SELECT DISTINCT category FROM products WHERE is_active = TRUE "
                        + "ORDER BY 1 ASC", String.class);
    }

    public Optional<ProductRow> findById(int id) {
        return jdbc.query("SELECT " + COLS + " FROM products WHERE id = ?", MAPPER, id).stream().findFirst();
    }

    public void lockById(int id) {
        jdbc.query("SELECT id FROM products WHERE id = ? FOR UPDATE", rs -> null, id);
    }

    public Optional<ProductRow> findBySku(String sku, Integer excludeId) {
        return jdbc.query(
                "SELECT " + COLS + " FROM products WHERE LOWER(sku_or_id) = LOWER(?) "
                        + "AND (CAST(? AS INTEGER) IS NULL OR id <> CAST(? AS INTEGER))",
                MAPPER, sku, excludeId, excludeId).stream().findFirst();
    }

    public ProductRow create(String sku, String name, String category, boolean isMisc,
                             BigDecimal purchasePrice, BigDecimal sellingPrice, int currentStock,
                             int minStockThreshold, String supplier, Integer createdBy) {
        return jdbc.queryForObject(
                "INSERT INTO products (sku_or_id, name, category, is_misc, purchase_price, selling_price, "
                        + "current_stock, min_stock_threshold, supplier, created_by) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING " + COLS,
                MAPPER, sku, name, category, isMisc, purchasePrice, sellingPrice,
                currentStock, minStockThreshold, supplier, createdBy);
    }

    public ProductRow update(int id, Map<String, Object> fields) {
        List<String> sets = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            if (!UPDATABLE.contains(entry.getKey())) continue;
            sets.add(entry.getKey() + " = ?");
            params.add(entry.getValue());
        }
        if (sets.isEmpty()) return findById(id).orElseThrow();
        params.add(id);
        jdbc.update("UPDATE products SET " + String.join(", ", sets) + " WHERE id = ?", params.toArray());
        return findById(id).orElseThrow();
    }

    public ProductRow adjustStock(int id, int delta) {
        return jdbc.queryForObject(
                "UPDATE products SET current_stock = current_stock + ? WHERE id = ? RETURNING " + COLS,
                MAPPER, delta, id);
    }

    public ProductRow setStock(int id, int newStock) {
        return jdbc.queryForObject(
                "UPDATE products SET current_stock = ? WHERE id = ? RETURNING " + COLS, MAPPER, newStock, id);
    }

    public ProductRow setActive(int id, boolean active) {
        return jdbc.queryForObject(
                "UPDATE products SET is_active = ? WHERE id = ? RETURNING " + COLS, MAPPER, active, id);
    }

    public ProductRow setCost(int id, BigDecimal newCost) {
        return jdbc.queryForObject(
                "UPDATE products SET purchase_price = ? WHERE id = ? RETURNING " + COLS, MAPPER, newCost, id);
    }

    public ProductRow setCostAndStock(int id, BigDecimal newCost, int stockDelta) {
        return jdbc.queryForObject(
                "UPDATE products SET purchase_price = ?, current_stock = current_stock + ? "
                        + "WHERE id = ? RETURNING " + COLS,
                MAPPER, newCost, stockDelta, id);
    }
}
