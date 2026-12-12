package com.tripsync.expense.dto;

import com.tripsync.expense.entity.ExpenseCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Used for both POST (create) and PUT (replace) of an expense.
 * paidById is optional and defaults to the authenticated user; it must be a trip member.
 * The split shareAmounts must add up exactly to amount.
 */
public record CreateExpenseRequest(
        @NotBlank
        @Size(max =150)
        String title,

        @Size(max = 1000)
        String description,

        @NotNull
        ExpenseCategory category,

        @NotNull
        @DecimalMin(value = "0.01")
        @Digits(integer = 10,fraction = 2)
        BigDecimal amount,

        @NotNull
        LocalDate expenseDate,

        Long paidById,

        @NotNull
        @Size(min=1)
        List<@Valid @NotNull ExpenseSplitRequest>splits

) {
}
