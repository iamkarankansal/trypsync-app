package com.tripsync.expense.dto;

import com.tripsync.expense.entity.ExpenseCategory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record ExpenseResponse(
        Long id,
        Long tripId,
        String title,
        String description,
        ExpenseCategory category,
        BigDecimal amount,
        LocalDate expenseDate,
        Long paidById,
        String paidByName,
        List<ExpenseSplitResponse> splits,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
