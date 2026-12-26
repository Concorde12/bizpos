package com.bizpos.model;

import java.time.OffsetDateTime;

/** One immutable audit_logs row. */
public record AuditRow(
        long id,
        Integer userId,
        String userName,
        String userEmail,
        String action,
        String targetTable,
        String targetId,
        String oldValue,
        String newValue,
        String ipAddress,
        OffsetDateTime createdAt) {
}
