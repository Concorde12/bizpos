package com.bizpos.service;

import com.bizpos.repository.CategoryRepository;
import com.bizpos.repository.CategoryRepository.CategoryRow;
import com.bizpos.util.ApiException;
import com.bizpos.util.Maps;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class CategoryService {

    private final CategoryRepository categories;
    private final AuditService audit;

    public CategoryService(CategoryRepository categories, AuditService audit) {
        this.categories = categories;
        this.audit = audit;
    }

    private static Map<String, Object> serialize(CategoryRow row) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", row.id());
        out.put("name", row.name());
        out.put("description", row.description());
        out.put("is_active", row.active());
        out.put("product_count", row.productCount());
        out.put("created_at", row.createdAt() == null ? null : row.createdAt().toInstant().toString());
        out.put("updated_at", row.updatedAt() == null ? null : row.updatedAt().toInstant().toString());
        return out;
    }

    private static String cleanName(String input) {
        String name = input == null ? "" : input.trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 80) {
            throw new ApiException(422, "Category name must be 1 to 80 characters.", "VALIDATION_ERROR");
        }
        return name;
    }

    private static String cleanDescription(String input) {
        if (input == null) return null;
        String text = input.trim();
        if (text.length() > 255) text = text.substring(0, 255);
        return text.isEmpty() ? null : text;
    }

    public Map<String, Object> list(boolean includeInactive) {
        List<Map<String, Object>> items = categories.list(includeInactive).stream().map(CategoryService::serialize).toList();
        return Maps.of("categories", items);
    }

    @Transactional
    public Map<String, Object> create(int adminId, String nameInput, String descriptionInput, String ip) {
        String name = cleanName(nameInput);
        String description = cleanDescription(descriptionInput);
        if (categories.findByName(name, null).isPresent()) {
            throw new ApiException(409, "A category with this name already exists.", "CATEGORY_TAKEN");
        }
        CategoryRow created = categories.create(name, description, adminId);
        audit.log(new AuditService.Entry(adminId, "CATEGORY_CREATED", "categories", String.valueOf(created.id()),
                null, Maps.of("name", created.name(), "description", created.description()), ip));
        return Maps.of("category", serialize(created), "message", "Category created.");
    }

    @Transactional
    public Map<String, Object> update(int adminId, int id, String nameInput, String descriptionInput, String ip) {
        categories.findById(id)
                .orElseThrow(() -> new ApiException(404, "Category not found.", "NOT_FOUND"));
        String name = cleanName(nameInput);
        String description = cleanDescription(descriptionInput);
        if (categories.findByName(name, id).isPresent()) {
            throw new ApiException(409, "A category with this name already exists.", "CATEGORY_TAKEN");
        }
        CategoryRow updated = categories.update(id, name, description);
        audit.log(new AuditService.Entry(adminId, "CATEGORY_UPDATED", "categories", String.valueOf(id),
                null, Maps.of("name", updated.name(), "description", updated.description()), ip));
        return Maps.of("category", serialize(updated), "message", "Category updated.");
    }

    @Transactional
    public Map<String, Object> setActive(int adminId, int id, boolean active, String ip) {
        CategoryRow current = categories.findById(id)
                .orElseThrow(() -> new ApiException(404, "Category not found.", "NOT_FOUND"));
        if (current.active() == active) {
            throw new ApiException(409, active ? "Category is already active." : "Category is already inactive.",
                    active ? "ALREADY_ACTIVE" : "ALREADY_INACTIVE");
        }
        CategoryRow updated = categories.setActive(id, active);
        audit.log(new AuditService.Entry(adminId, active ? "CATEGORY_RESTORED" : "CATEGORY_DEACTIVATED",
                "categories", String.valueOf(id),
                Maps.of("name", current.name(), "is_active", current.active()),
                Maps.of("name", updated.name(), "is_active", updated.active()), ip));
        return Maps.of("category", serialize(updated),
                "message", active ? "Category restored." : "Category deactivated.");
    }

    @SuppressWarnings("unused")
    private static CategoryRow unused(CategoryRow row) {
        return row;
    }
}
