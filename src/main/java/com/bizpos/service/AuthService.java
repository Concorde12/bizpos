package com.bizpos.service;

import com.bizpos.config.AppProperties;
import com.bizpos.dto.AuthDtos.ChangePasswordRequest;
import com.bizpos.dto.AuthDtos.LoginRequest;
import com.bizpos.dto.AuthDtos.RegisterRequest;
import com.bizpos.model.UserRow;
import com.bizpos.repository.UserRepository;
import com.bizpos.security.AuthUser;
import com.bizpos.security.Cookies;
import com.bizpos.security.JwtService;
import com.bizpos.util.ApiException;
import com.bizpos.util.Maps;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class AuthService {

    private final UserRepository users;
    private final AuditService audit;
    private final JwtService jwt;
    private final AppProperties props;
    private final BCryptPasswordEncoder encoder;
    private final String dummyHash;

    public AuthService(UserRepository users, AuditService audit, JwtService jwt, AppProperties props) {
        this.users = users;
        this.audit = audit;
        this.jwt = jwt;
        this.props = props;
        this.encoder = new BCryptPasswordEncoder(props.getBcryptRounds());
        // Keeps sign-in timing similar when the email is unknown
        this.dummyHash = encoder.encode("timing-protection-only");
    }

    @Transactional
    public Map<String, Object> register(RegisterRequest req, String ip) {
        String fullName = req.fullName() == null ? "" : req.fullName().trim();
        if (fullName.length() < 2 || fullName.length() > 120) {
            throw new ApiException(422, "Full name must be 2 to 120 characters.", "VALIDATION_ERROR");
        }
        String email = req.email() == null ? "" : req.email().trim().toLowerCase();

        if (users.findByEmail(email).isPresent()) {
            throw new ApiException(409, "An account with this email already exists.", "EMAIL_TAKEN");
        }

        String passwordHash = encoder.encode(req.password());
        UserRow created = users.create(fullName, email, passwordHash);

        audit.log(new AuditService.Entry(created.id(), "USER_REGISTERED", "users", String.valueOf(created.id()),
                null,
                Maps.of("full_name", created.fullName(), "email", created.email(), "status", created.status()),
                ip));

        return Maps.of(
                "message", "Registration received. An Admin must approve your account before you can sign in.",
                "user", Maps.of("id", created.id(), "full_name", created.fullName(), "email", created.email(), "status", created.status()));
    }

    public Map<String, Object> login(LoginRequest req, String ip, HttpServletResponse res) {
        String email = req.email() == null ? "" : req.email().trim().toLowerCase();
        UserRow user = users.findByEmail(email).orElse(null);

        String hash = user != null ? user.passwordHash() : dummyHash;
        boolean passwordOk = encoder.matches(req.password(), hash);

        if (user == null || !passwordOk) {
            audit.logSafe(new AuditService.Entry(user != null ? user.id() : null, "LOGIN_FAILED", "users",
                    user != null ? String.valueOf(user.id()) : null, null,
                    Maps.of("email", email, "reason", "INVALID_CREDENTIALS"), ip));
            throw new ApiException(401, "Invalid email or password.", "INVALID_CREDENTIALS");
        }

        if ("PENDING".equals(user.status())) {
            audit.logSafe(new AuditService.Entry(user.id(), "LOGIN_BLOCKED", "users", String.valueOf(user.id()),
                    null, Maps.of("email", email, "reason", "ACCOUNT_PENDING"), ip));
            throw new ApiException(403, "Your account is waiting for Admin approval.", "ACCOUNT_PENDING");
        }
        if ("REJECTED".equals(user.status())) {
            audit.logSafe(new AuditService.Entry(user.id(), "LOGIN_BLOCKED", "users", String.valueOf(user.id()),
                    null, Maps.of("email", email, "reason", "ACCOUNT_REJECTED"), ip));
            throw new ApiException(403, "Your account was rejected by an Admin. Contact the business owner.", "ACCOUNT_REJECTED");
        }
        boolean validRole = "Admin".equals(user.role()) || "Staff".equals(user.role());
        if (!"ACTIVE".equals(user.status()) || !validRole) {
            throw new ApiException(403, "Your account is not active. Contact an Admin.", "ACCOUNT_INACTIVE");
        }

        String token = jwt.createToken(user.id(), user.role());
        Cookies.addAuthCookie(res, token, props.getSessionHours(), props.isCookieSecure());
        users.touchLastLogin(user.id());

        audit.logSafe(new AuditService.Entry(user.id(), "LOGIN_SUCCESS", "users", String.valueOf(user.id()),
                null, Maps.of("role", user.role()), ip));

        return Maps.of("user", Maps.of(
                "id", user.id(),
                "full_name", user.fullName(),
                "email", user.email(),
                "role", user.role(),
                "job_title", user.jobTitle() == null ? "" : user.jobTitle(),
                "permissions", com.bizpos.security.Permissions.effective(user.role(), user.permissions()),
                "status", user.status()));
    }

    public Map<String, Object> logout(AuthUser user, String ip, HttpServletResponse res) {
        Cookies.clearAuthCookie(res, props.isCookieSecure());
        audit.logSafe(new AuditService.Entry(user.id(), "LOGOUT", "users", String.valueOf(user.id()), null, null, ip));
        return Maps.of("message", "Signed out.");
    }

    public Map<String, Object> changePassword(AuthUser user, ChangePasswordRequest req, String ip) {
        UserRow dbUser = users.findById(user.id())
                .orElseThrow(() -> new ApiException(401, "Your account no longer exists.", "AUTH_INVALID"));

        if (!encoder.matches(req.currentPassword(), dbUser.passwordHash())) {
            throw new ApiException(400, "Current password is not correct.", "WRONG_PASSWORD");
        }
        if (encoder.matches(req.newPassword(), dbUser.passwordHash())) {
            throw new ApiException(400, "The new password must be different from the current password.", "PASSWORD_UNCHANGED");
        }

        users.updatePassword(user.id(), encoder.encode(req.newPassword()));
        audit.logSafe(new AuditService.Entry(user.id(), "PASSWORD_CHANGED", "users", String.valueOf(user.id()),
                null, Maps.of("changed_at", java.time.Instant.now().toString()), ip));
        return Maps.of("message", "Password changed.");
    }
}
