package com.tripsync.expense.dto;

import java.math.BigDecimal;

/** A suggested payment that helps settle the trip: "from" pays "to" this amount. */
public record SettlementSuggestion(
        Long fromUserId,
        String fromName,
        Long toUserId,
        String toName,
        BigDecimal amount
) {
}
