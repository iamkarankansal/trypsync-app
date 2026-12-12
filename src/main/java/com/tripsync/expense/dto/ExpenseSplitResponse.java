package com.tripsync.expense.dto;

import java.math.BigDecimal;

public record ExpenseSplitResponse(
        Long userId,
        String fullName,
        BigDecimal shareAmount
) {
}
