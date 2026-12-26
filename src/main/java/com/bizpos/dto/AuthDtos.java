package com.bizpos.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request bodies for the auth endpoints. JSON field names are snake_case. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank(message = "Full name is required.")
            @Size(min = 2, max = 120, message = "Full name must be 2 to 120 characters.")
            String fullName,

            @NotBlank(message = "Email is required.")
            @Email(message = "Enter a valid email address.")
            @Size(max = 255, message = "Email is too long.")
            String email,

            @NotBlank(message = "Password is required.")
            @Size(min = 8, max = 128, message = "Password must be 8 to 128 characters.")
            @Pattern(regexp = ".*[A-Za-z].*", message = "Password must contain at least one letter.")
            @Pattern(regexp = "(?s).*\\d.*", message = "Password must contain at least one number.")
            String password) {
    }

    public record LoginRequest(
            @NotBlank(message = "Email is required.")
            @Email(message = "Enter a valid email address.")
            @Size(max = 255, message = "Email is too long.")
            String email,

            @NotBlank(message = "Password is required.")
            @Size(min = 1, max = 128, message = "Password is required.")
            String password) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Current password is required.")
            @Size(max = 128, message = "Current password is required.")
            String currentPassword,

            @NotBlank(message = "Password is required.")
            @Size(min = 8, max = 128, message = "Password must be 8 to 128 characters.")
            @Pattern(regexp = ".*[A-Za-z].*", message = "Password must contain at least one letter.")
            @Pattern(regexp = "(?s).*\\d.*", message = "Password must contain at least one number.")
            String newPassword) {
    }
}
