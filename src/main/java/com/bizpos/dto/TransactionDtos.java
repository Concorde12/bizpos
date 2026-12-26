package com.bizpos.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** Request bodies for sales, purchases, expenses, refunds and voids. */
public final class TransactionDtos {

    private TransactionDtos() {
    }

    public record SaleItem(
            @NotNull(message = "Each sale item must have a valid product.")
            @Min(value = 1, message = "Each sale item must have a valid product.")
            Integer productId,

            @NotNull(message = "Each sale quantity must be a whole number of 1 or more.")
            @Min(value = 1, message = "Each sale quantity must be a whole number of 1 or more.")
            @Max(value = 100000, message = "Each sale quantity must be a whole number of 1 or more.")
            Integer quantity,

            @DecimalMin(value = "0", message = "Unit price must be a number of 0 or more.")
            @DecimalMax(value = "9999999999", message = "Unit price must be a number of 0 or more.")
            BigDecimal unitPrice) {
    }

    public record SaleRequest(
            @NotBlank(message = "Payment method must be Cash, Mobile Money, or Bank/Card.")
            String paymentMethod,

            @NotEmpty(message = "Add at least one item to the sale.")
            @Size(max = 50, message = "A sale can have at most 50 line items.")
            @Valid
            List<SaleItem> items,

            @Size(max = 500, message = "Note must be 500 characters or less.")
            String referenceNote) {
    }

    public record ExpenseRequest(
            @NotBlank(message = "Expense category is required.")
            @Size(min = 2, max = 80, message = "Expense category must be 2 to 80 characters.")
            String category,

            @NotBlank(message = "Expense description is required.")
            @Size(min = 2, max = 160, message = "Expense description must be 2 to 160 characters.")
            String description,

            @NotNull(message = "Expense amount must be a number greater than 0.")
            @DecimalMin(value = "0", inclusive = false, message = "Expense amount must be a number greater than 0.")
            @DecimalMax(value = "9999999999", message = "Expense amount must be a number greater than 0.")
            BigDecimal totalAmount,

            @NotBlank(message = "Payment method must be Cash, Mobile Money, or Bank/Card.")
            String paymentMethod,

            @Size(max = 500, message = "Note must be 500 characters or less.")
            String referenceNote) {
    }

    public record PurchaseRequest(
            @NotNull(message = "Select a valid product.")
            @Min(value = 1, message = "Select a valid product.")
            Integer productId,

            @NotNull(message = "Quantity must be a whole number of 1 or more.")
            @Min(value = 1, message = "Quantity must be a whole number of 1 or more.")
            @Max(value = 1000000, message = "Quantity must be a whole number of 1 or more.")
            Integer quantity,

            @NotNull(message = "Unit cost must be a number greater than 0.")
            @DecimalMin(value = "0", inclusive = false, message = "Unit cost must be a number greater than 0.")
            @DecimalMax(value = "9999999999", message = "Unit cost must be a number greater than 0.")
            BigDecimal unitCost,

            @NotBlank(message = "Payment method must be Cash, Mobile Money, or Bank/Card.")
            String paymentMethod,

            @Size(max = 500, message = "Note must be 500 characters or less.")
            String referenceNote) {
    }

    public record RefundRequest(
            @NotNull(message = "Select a valid sale transaction.")
            @Min(value = 1, message = "Select a valid sale transaction.")
            Long transactionId,

            @NotNull(message = "Refund quantity must be a whole number of 1 or more.")
            @Min(value = 1, message = "Refund quantity must be a whole number of 1 or more.")
            @Max(value = 1000000, message = "Refund quantity must be a whole number of 1 or more.")
            Integer quantity,

            @Size(max = 500, message = "Reason must be 500 characters or less.")
            String reason) {
    }

    public record VoidRequest(
            @NotBlank(message = "A void reason is required.")
            @Size(min = 3, max = 500, message = "Void reason must be 3 to 500 characters.")
            String reason) {
    }
}
