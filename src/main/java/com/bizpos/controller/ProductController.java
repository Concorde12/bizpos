package com.bizpos.controller;

import com.bizpos.dto.ProductDtos.ProductRequest;
import com.bizpos.dto.ProductDtos.StockAdjustRequest;
import com.bizpos.security.AuthInterceptor;
import com.bizpos.security.AuthUser;
import com.bizpos.security.Permissions;
import com.bizpos.security.RequirePermission;
import com.bizpos.service.ProductService;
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
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    @RequirePermission(Permissions.PRODUCTS_VIEW)
    public Map<String, Object> list(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                    @RequestParam(required = false) String search,
                                    @RequestParam(required = false) String category,
                                    @RequestParam(name = "low_stock", required = false) String lowStock,
                                    @RequestParam(name = "include_inactive", required = false) String includeInactive) {
        return productService.listProducts(user, search, category, lowStock, includeInactive);
    }

    @GetMapping("/{id}")
    @RequirePermission(Permissions.PRODUCTS_VIEW)
    public Map<String, Object> get(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                   @PathVariable int id) {
        return productService.getProduct(user, id);
    }

    @PostMapping
    @RequirePermission(Permissions.PRODUCTS_MANAGE)
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@Valid @RequestBody ProductRequest req,
                                      @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                      HttpServletRequest http) {
        return productService.createProduct(admin.id(), req, Web.ip(http));
    }

    @PutMapping("/{id}")
    @RequirePermission(Permissions.PRODUCTS_MANAGE)
    public Map<String, Object> update(@PathVariable int id, @Valid @RequestBody ProductRequest req,
                                      @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                      HttpServletRequest http) {
        return productService.updateProduct(admin.id(), id, req, Web.ip(http));
    }

    @PatchMapping("/{id}/stock")
    @RequirePermission(Permissions.PRODUCTS_MANAGE)
    public Map<String, Object> adjustStock(@PathVariable int id, @Valid @RequestBody StockAdjustRequest req,
                                           @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                           HttpServletRequest http) {
        return productService.adjustStock(admin.id(), id, req, Web.ip(http));
    }

    /** Restore a deactivated item. */
    @PatchMapping("/{id}/activate")
    @RequirePermission(Permissions.PRODUCTS_MANAGE)
    public Map<String, Object> activate(@PathVariable int id,
                                        @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                        HttpServletRequest http) {
        return productService.activateProduct(admin.id(), id, Web.ip(http));
    }

    /** Soft delete only: marks the item inactive and keeps all history. */
    @DeleteMapping("/{id}")
    @RequirePermission(Permissions.PRODUCTS_MANAGE)
    public Map<String, Object> deactivate(@PathVariable int id,
                                          @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                          HttpServletRequest http) {
        return productService.deactivateProduct(admin.id(), id, Web.ip(http));
    }
}
