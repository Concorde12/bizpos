package com.bizpos.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Request bodies for Admin user management and RBAC. */
public final class UserDtos {

    private UserDtos() {
    }

    public record ApproveRequest(
            @NotBlank(message = "Role is required.")
            @Pattern(regexp = "Admin|Staff", message = "Role must be Admin or Staff.")
            String role,

            @Size(max = 80, message = "Job title must be 80 characters or less.")
            String jobTitle,

            List<String> permissions) {
    }

    public record RejectRequest(
            @Size(max = 255, message = "Reason must be 255 characters or less.")
            String reason) {
    }

    /** Admin edit of an active (or inactive) account: job title, role, and Staff permissions. */
    public record UpdateAccessRequest(
            @Size(max = 80, message = "Job title must be 80 characters or less.")
            String jobTitle,

            @Pattern(regexp = "Admin|Staff", message = "Role must be Admin or Staff.")
            String role,

            List<String> permissions) {
    }
}
