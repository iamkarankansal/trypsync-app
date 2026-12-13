package com.tripsync.planner.dto;

import com.tripsync.expense.entity.ExpenseCategory;

import java.math.BigDecimal;

public record AiBudgetLine(ExpenseCategory category, BigDecimal amount, String note) {
}
