package com.bizpos.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** One row of the products table. */
public record ProductRow(
        int id,
        String skuOrId,
        String name,
        String category,
        boolean isMisc,
        BigDecimal purchasePrice,
        BigDecimal sellingPrice,
        int currentStock,
        int minStockThreshold,
        String supplier,
        boolean isActive,
        Integer createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
