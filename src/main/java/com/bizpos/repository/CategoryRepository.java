package com.bizpos.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class CategoryRepository {

    public record CategoryRow(int id, String name, String description, boolean active,
                              int productCount, Integer createdBy, java.time.OffsetDateTime createdAt,
                              java.time.OffsetDateTime updatedAt) {
    }

    private static final String SELECT = """
            SELECT c.id, c.name, c.description, c.is_active, c.created_by, c.created_at, c.updated_at,
                   (SELECT COUNT(*) FROM products p WHERE LOWER(p.category) = LOWER(c.name))::int AS product_count
            FROM categories c
            """;

    private static final RowMapper<CategoryRow> MAPPER = (rs, i) -> new CategoryRow(
            rs.getInt("id"),
            rs.getString("name"),
            rs.getString("description"),
            rs.getBoolean("is_active"),
            rs.getInt("product_count"),
            rs.getObject("created_by", Integer.class),
            rs.getObject("created_at", java.time.OffsetDateTime.class),
            rs.getObject("updated_at", java.time.OffsetDateTime.class));

    private final JdbcTemplate jdbc;

    public CategoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<CategoryRow> list(boolean includeInactive) {
        String sql = SELECT + (includeInactive ? "" : " WHERE c.is_active = TRUE") + " ORDER BY c.name ASC";
        return jdbc.query(sql, MAPPER);
    }

    public Optional<CategoryRow> findById(int id) {
        return jdbc.query(SELECT + " WHERE c.id = ?", MAPPER, id).stream().findFirst();
    }

    public Optional<CategoryRow> findByName(String name, Integer excludeId) {
        return jdbc.query(SELECT + " WHERE LOWER(c.name) = LOWER(?) "
                        + "AND (CAST(? AS INTEGER) IS NULL OR c.id <> CAST(? AS INTEGER))",
                MAPPER, name, excludeId, excludeId).stream().findFirst();
    }

    public CategoryRow create(String name, String description, Integer createdBy) {
        Integer id = jdbc.queryForObject(
                "INSERT INTO categories (name, description, created_by) VALUES (?, ?, ?) RETURNING id",
                Integer.class, name, description, createdBy);
        return findById(id).orElseThrow();
    }

    public CategoryRow update(int id, String name, String description) {
        jdbc.update("UPDATE categories SET name = ?, description = ? WHERE id = ?", name, description, id);
        return findById(id).orElseThrow();
    }

    public CategoryRow setActive(int id, boolean active) {
        jdbc.update("UPDATE categories SET is_active = ? WHERE id = ?", active, id);
        return findById(id).orElseThrow();
    }
}
