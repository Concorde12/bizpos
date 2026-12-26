package com.bizpos.model;

import java.time.OffsetDateTime;

/** One row of the users table (plus approver/rejecter names when joined). */
public record UserRow(
        int id,
        String fullName,
        String email,
        String passwordHash,
        String role,
        String jobTitle,
        String permissions,
        String status,
        Integer approvedBy,
        OffsetDateTime approvedAt,
        Integer rejectedBy,
        OffsetDateTime rejectedAt,
        String rejectionReason,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt,
        String approvedByName,
        String rejectedByName) {
}
