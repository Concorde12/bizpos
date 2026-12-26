package com.bizpos.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** One row of the unified ledger (plus names and refunded quantity when joined). */
public record TransactionRow(
        long id,
        String groupId,
        OffsetDateTime createdAt,
        String type,
        String category,
        String itemOrServiceName,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal unitCostSnapshot,
        BigDecimal totalAmount,
        String paymentMethod,
        String referenceNote,
        int createdBy,
        String createdByName,
        Integer productId,
        Long refundOfId,
        boolean isVoided,
        Integer voidedBy,
        OffsetDateTime voidedAt,
        String voidReason,
        String voidedByName,
        int refundedQuantity) {
}
