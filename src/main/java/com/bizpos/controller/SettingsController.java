package com.bizpos.controller;

import com.bizpos.security.AuthInterceptor;
import com.bizpos.security.AuthUser;
import com.bizpos.security.Permissions;
import com.bizpos.security.RequirePermission;
import com.bizpos.service.SettingsService;
import com.bizpos.util.ApiException;
import com.bizpos.util.Web;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Business settings.
 * GET: Admin, settings.manage, or users.manage (the user editor reads the permission catalog).
 * PUT: Admin or settings.manage.
 */
@RestController
@RequestMapping("/api/settings")
public class SettingsController {

    private final SettingsService settings;

    public SettingsController(SettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    public Map<String, Object> get(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user) {
        boolean allowed = "Admin".equals(user.role())
                || user.permissions().contains(Permissions.SETTINGS_MANAGE)
                || user.permissions().contains(Permissions.USERS_MANAGE);
        if (!allowed) {
            throw new ApiException(403, "You do not have permission to do this action.", "FORBIDDEN");
        }
        return settings.adminPayload();
    }

    @PutMapping
    @RequirePermission(Permissions.SETTINGS_MANAGE)
    public Map<String, Object> update(@RequestBody Map<String, Object> body,
                                      @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                      HttpServletRequest http) {
        return settings.update(user.id(), body, Web.ip(http));
    }
}
