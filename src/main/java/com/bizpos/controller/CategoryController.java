package com.bizpos.controller;

import com.bizpos.dto.CategoryDtos.CategoryRequest;
import com.bizpos.security.Permissions;
import com.bizpos.security.RequirePermission;
import com.bizpos.security.AuthInterceptor;
import com.bizpos.security.AuthUser;
import com.bizpos.service.CategoryService;
import com.bizpos.util.Web;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public Map<String, Object> list(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                    @RequestParam(name = "include_inactive", required = false) String includeInactive) {
        boolean include = ("Admin".equals(user.role()) || user.permissions().contains(Permissions.CATEGORIES_MANAGE)) && includeInactive != null
                && includeInactive.trim().equalsIgnoreCase("true");
        return categoryService.list(include);
    }

    @PostMapping
    @RequirePermission(Permissions.CATEGORIES_MANAGE)
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@Valid @RequestBody CategoryRequest req,
                                      @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                      HttpServletRequest http) {
        return categoryService.create(admin.id(), req.name(), req.description(), Web.ip(http));
    }

    @PutMapping("/{id}")
    @RequirePermission(Permissions.CATEGORIES_MANAGE)
    public Map<String, Object> update(@PathVariable int id, @Valid @RequestBody CategoryRequest req,
                                      @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                      HttpServletRequest http) {
        return categoryService.update(admin.id(), id, req.name(), req.description(), Web.ip(http));
    }

    @PatchMapping("/{id}/restore")
    @RequirePermission(Permissions.CATEGORIES_MANAGE)
    public Map<String, Object> restore(@PathVariable int id,
                                       @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                       HttpServletRequest http) {
        return categoryService.setActive(admin.id(), id, true, Web.ip(http));
    }

    /** Soft delete: category becomes inactive. Products keep their category text. */
    @DeleteMapping("/{id}")
    @RequirePermission(Permissions.CATEGORIES_MANAGE)
    public Map<String, Object> deactivate(@PathVariable int id,
                                          @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                          HttpServletRequest http) {
        return categoryService.setActive(admin.id(), id, false, Web.ip(http));
    }
}
