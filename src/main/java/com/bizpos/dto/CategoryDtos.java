package com.bizpos.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request bodies for product categories. */
public final class CategoryDtos {

    private CategoryDtos() {
    }

    public record CategoryRequest(
            @NotBlank(message = "Category name is required.")
            @Size(max = 80, message = "Category name must be 80 characters or less.")
            String name,

            @Size(max = 255, message = "Description must be 255 characters or less.")
            String description) {
    }
}
