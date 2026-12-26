package com.bizpos.controller;

import com.bizpos.dto.UserDtos.ApproveRequest;
import com.bizpos.dto.UserDtos.RejectRequest;
import com.bizpos.dto.UserDtos.UpdateAccessRequest;
import com.bizpos.security.Permissions;
import com.bizpos.security.RequirePermission;
import com.bizpos.security.AuthInterceptor;
import com.bizpos.security.AuthUser;
import com.bizpos.service.UserService;
import com.bizpos.util.Maps;
import com.bizpos.util.Web;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Admin or Staff with users.manage: user approvals, job titles, and role/permission (RBAC) management. */
@RestController
@RequestMapping("/api/users")
@RequirePermission(Permissions.USERS_MANAGE)
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String status) {
        return Maps.of("users", userService.listUsers(status));
    }

    @PatchMapping("/{id}/approve")
    public Map<String, Object> approve(@PathVariable int id, @Valid @RequestBody ApproveRequest req,
                                       @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                       HttpServletRequest http) {
        return userService.approveUser(admin.id(), id, req, Web.ip(http));
    }

    @PatchMapping("/{id}/reject")
    public Map<String, Object> reject(@PathVariable int id, @RequestBody(required = false) RejectRequest req,
                                      @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                      HttpServletRequest http) {
        return userService.rejectUser(admin.id(), id, req == null ? null : req.reason(), Web.ip(http));
    }

    /** Edit job title, role and permissions. */
    @PatchMapping("/{id}")
    public Map<String, Object> update(@PathVariable int id, @Valid @RequestBody UpdateAccessRequest req,
                                      @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                      HttpServletRequest http) {
        return userService.updateAccess(admin.id(), id, req, Web.ip(http));
    }
}
