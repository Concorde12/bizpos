package com.bizpos.controller;

import com.bizpos.security.AdminOnly;
import com.bizpos.security.AuthInterceptor;
import com.bizpos.security.AuthUser;
import com.bizpos.service.SettingsService;
import com.bizpos.util.Web;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Admin only: business settings. */
@RestController
@RequestMapping("/api/settings")
@AdminOnly
public class SettingsController {

    private final SettingsService settings;

    public SettingsController(SettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    public Map<String, Object> get() {
        return settings.adminPayload();
    }

    @PutMapping
    public Map<String, Object> update(@RequestBody Map<String, Object> body,
                                      @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                      HttpServletRequest http) {
        return settings.update(admin.id(), body, Web.ip(http));
    }
}
