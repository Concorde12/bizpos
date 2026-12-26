package com.bizpos.controller;

import com.bizpos.config.AppProperties;
import com.bizpos.dto.AuthDtos.ChangePasswordRequest;
import com.bizpos.dto.AuthDtos.LoginRequest;
import com.bizpos.dto.AuthDtos.RegisterRequest;
import com.bizpos.security.AuthInterceptor;
import com.bizpos.security.AuthUser;
import com.bizpos.security.Cookies;
import com.bizpos.security.CsrfFilter;
import com.bizpos.security.Permissions;
import com.bizpos.service.AuthService;
import com.bizpos.util.Maps;
import com.bizpos.util.Web;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.SecureRandom;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final AuthService authService;
    private final AppProperties props;

    public AuthController(AuthService authService, AppProperties props) {
        this.authService = authService;
        this.props = props;
    }

    private static String newCsrfToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(64);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    @GetMapping("/csrf")
    public Map<String, Object> csrf(HttpServletRequest req, HttpServletResponse res) {
        String existing = Cookies.readCookie(req, Cookies.CSRF_COOKIE);
        String token = existing != null && CsrfFilter.TOKEN_PATTERN.matcher(existing).matches()
                ? existing
                : newCsrfToken();
        Cookies.addCsrfCookie(res, token, props.getSessionHours(), props.isCookieSecure());
        return Maps.of("csrfToken", token);
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> register(@Valid @RequestBody RegisterRequest req, HttpServletRequest http) {
        return authService.register(req, Web.ip(http));
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginRequest req, HttpServletRequest http,
                                     HttpServletResponse res) {
        return authService.login(req, Web.ip(http), res);
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                      HttpServletRequest http, HttpServletResponse res) {
        return authService.logout(user, Web.ip(http), res);
    }

    @GetMapping("/me")
    public Map<String, Object> me(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user) {
        return Maps.of("user", Maps.of(
                "id", user.id(),
                "full_name", user.fullName(),
                "email", user.email(),
                "role", user.role(),
                "job_title", user.jobTitle() == null ? "" : user.jobTitle(),
                "permissions", user.permissions(),
                "permission_details", Permissions.details(user.permissions()),
                "status", user.status()));
    }

    @PostMapping("/change-password")
    public Map<String, Object> changePassword(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                              @Valid @RequestBody ChangePasswordRequest req,
                                              HttpServletRequest http) {
        return authService.changePassword(user, req, Web.ip(http));
    }
}
