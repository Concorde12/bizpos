package com.bizpos.controller;

import com.bizpos.dto.TransactionDtos.ExpenseRequest;
import com.bizpos.dto.TransactionDtos.PurchaseRequest;
import com.bizpos.dto.TransactionDtos.RefundRequest;
import com.bizpos.dto.TransactionDtos.SaleRequest;
import com.bizpos.dto.TransactionDtos.VoidRequest;
import com.bizpos.security.AuthInterceptor;
import com.bizpos.security.AuthUser;
import com.bizpos.security.Permissions;
import com.bizpos.security.RequirePermission;
import com.bizpos.service.TransactionService;
import com.bizpos.util.Web;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @GetMapping
    public Map<String, Object> list(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                    @RequestParam(required = false) String page,
                                    @RequestParam(required = false) String limit,
                                    @RequestParam(required = false) String type,
                                    @RequestParam(name = "payment_method", required = false) String paymentMethod,
                                    @RequestParam(required = false) String status,
                                    @RequestParam(required = false) String from,
                                    @RequestParam(required = false) String to,
                                    @RequestParam(required = false) String months,
                                    @RequestParam(required = false) String search) {
        return transactionService.listTransactions(user, page, limit, type, paymentMethod, status, from, to, search, months);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                   @PathVariable long id) {
        return transactionService.getTransaction(user, id);
    }

    /** Staff and Admin: record a sale. */
    @PostMapping("/sale")
    @RequirePermission(Permissions.SALES_CREATE)
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> sale(@Valid @RequestBody SaleRequest req,
                                    @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                    HttpServletRequest http) {
        return transactionService.createSale(user, req, Web.ip(http));
    }

    /** Staff and Admin: log a basic expense. */
    @PostMapping("/expense")
    @RequirePermission(Permissions.EXPENSES_CREATE)
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> expense(@Valid @RequestBody ExpenseRequest req,
                                       @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user,
                                       HttpServletRequest http) {
        return transactionService.createExpense(user, req, Web.ip(http));
    }

    /** Admin only: stock purchase. */
    @PostMapping("/purchase")
    @RequirePermission(Permissions.PURCHASES_CREATE)
    
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> purchase(@Valid @RequestBody PurchaseRequest req,
                                        @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                        HttpServletRequest http) {
        return transactionService.createPurchase(admin.id(), req, Web.ip(http));
    }

    /** Admin only: refund. */
    @PostMapping("/refund")
    @RequirePermission(Permissions.TRANSACTIONS_VOID)
    
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> refund(@Valid @RequestBody RefundRequest req,
                                      @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                      HttpServletRequest http) {
        return transactionService.createRefund(admin.id(), req, Web.ip(http));
    }

    /** Admin only: void (soft delete) with a required reason. */
    @PostMapping("/{id}/void")
    @RequirePermission(Permissions.TRANSACTIONS_VOID)
    
    public Map<String, Object> voidTransaction(@PathVariable long id, @Valid @RequestBody VoidRequest req,
                                               @RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser admin,
                                               HttpServletRequest http) {
        return transactionService.voidTransaction(admin.id(), id, req.reason(), Web.ip(http));
    }
}
