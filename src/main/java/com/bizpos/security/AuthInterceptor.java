package com.bizpos.security;

import com.bizpos.model.UserRow;
import com.bizpos.repository.UserRepository;
import com.bizpos.util.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Authenticates every non-public /api request:
 *  - verifies the JWT auth cookie;
 *  - reloads the user from the database (status, role and permissions are always current);
 *  - rejects PENDING and REJECTED accounts with 403;
 *  - enforces @AdminOnly and @RequirePermission on controllers and handler methods.
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String AUTH_USER = "authUser";

    private final UserRepository users;
    private final JwtService jwt;

    public AuthInterceptor(UserRepository users, JwtService jwt) {
        this.users = users;
        this.jwt = jwt;
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        // No controller matched this API path: answer 404 before any auth check
        if (!(handler instanceof HandlerMethod hm)) {
            throw new ApiException(404, "API route not found.", "NOT_FOUND");
        }

        String token = Cookies.readCookie(req, Cookies.AUTH_COOKIE);
        if (token == null || token.isBlank()) {
            throw new ApiException(401, "Sign in is required.", "AUTH_REQUIRED");
        }

        Long userId = jwt.parseUserId(token);
        if (userId == null) {
            throw new ApiException(401, "Your session is invalid or has expired. Sign in again.", "AUTH_INVALID");
        }

        UserRow user = users.findById(userId.intValue())
                .orElseThrow(() -> new ApiException(401, "Your account no longer exists.", "AUTH_INVALID"));

        if ("PENDING".equals(user.status())) {
            throw new ApiException(403, "Your account is waiting for Admin approval.", "ACCOUNT_PENDING");
        }
        if ("REJECTED".equals(user.status())) {
            throw new ApiException(403, "Your account was rejected by an Admin.", "ACCOUNT_REJECTED");
        }
        boolean validRole = "Admin".equals(user.role()) || "Staff".equals(user.role());
        if (!"ACTIVE".equals(user.status()) || !validRole) {
            throw new ApiException(403, "Your account is not active. Contact an Admin.", "ACCOUNT_INACTIVE");
        }

        Set<String> granted = new LinkedHashSet<>(Permissions.effective(user.role(), user.permissions()));
        AuthUser authUser = new AuthUser(user.id(), user.fullName(), user.email(), user.role(),
                user.status(), user.jobTitle(), granted);
        req.setAttribute(AUTH_USER, authUser);

        boolean adminOnly = hm.getMethodAnnotation(AdminOnly.class) != null
                || hm.getBeanType().isAnnotationPresent(AdminOnly.class);
        if (adminOnly && !"Admin".equals(authUser.role())) {
            throw new ApiException(403, "You do not have permission to do this action.", "FORBIDDEN");
        }

        RequirePermission required = hm.getMethodAnnotation(RequirePermission.class);
        if (required == null) required = hm.getBeanType().getAnnotation(RequirePermission.class);
        if (required != null && !"Admin".equals(authUser.role()) && !granted.contains(required.value())) {
            throw new ApiException(403, "You do not have permission to do this action.", "FORBIDDEN");
        }
        return true;
    }
}
