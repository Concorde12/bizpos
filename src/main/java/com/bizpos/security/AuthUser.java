package com.bizpos.security;

import java.util.Set;

/** The signed-in user attached to each authenticated API request. */
public record AuthUser(int id, String fullName, String email, String role, String status,
                       String jobTitle, Set<String> permissions) {
}
