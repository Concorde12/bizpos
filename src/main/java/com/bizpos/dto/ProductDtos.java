package com.bizpos.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Request bodies for products, stock adjustments, and the financial ledger. */
public final class ProductDtos {

    private ProductDtos() {
    }

    /** Used for both create (skus/name/price checked in the service) and partial update. */
    public record ProductRequest(
            @Size(min = 1, max = 64, message = "SKU or ID must be 1 to 64 characters.")
            String skuOrId,

            @Size(min = 1, max = 160, message = "Name must be 1 to 160 characters.")
            String name,

            @Size(max = 80, message = "Category must be 80 characters or less.")
            String category,

            Boolean isMisc,

            @DecimalMin(value = "0", message = "Purchase price must be a number of 0 or more.")
            @DecimalMax(value = "9999999999", message = "Purchase price must be a number of 0 or more.")
            BigDecimal purchasePrice,

            @DecimalMin(value = "0", message = "Selling price must be a number of 0 or more.")
            @DecimalMax(value = "9999999999", message = "Selling price must be a number of 0 or more.")
            BigDecimal sellingPrice,

            @Min(value = 0, message = "Current stock must be a whole number of 0 or more.")
            @Max(value = 100000000, message = "Current stock must be a whole number of 0 or more.")
            Integer currentStock,

            @Min(value = 0, message = "Minimum stock must be a whole number of 0 or more.")
            @Max(value = 100000000, message = "Minimum stock must be a whole number of 0 or more.")
            Integer minStockThreshold,

            @Size(max = 160, message = "Supplier must be 160 characters or less.")
            String supplier) {
    }

    public record StockAdjustRequest(
            @NotNull(message = "New stock must be a whole number of 0 or more.")
            @Min(value = 0, message = "New stock must be a whole number of 0 or more.")
            @Max(value = 100000000, message = "New stock must be a whole number of 0 or more.")
            Integer newStock,

            @NotBlank(message = "A reason is required.")
            @Size(min = 3, max = 255, message = "Reason must be 3 to 255 characters.")
            String reason) {
    }
}
