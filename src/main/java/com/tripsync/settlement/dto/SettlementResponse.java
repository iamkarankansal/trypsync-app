package com.tripsync.settlement.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SettlementResponse(
        Long id,
        Long tripId,
        Long payerId,
        String payerName,
        Long payeeId,
        String payeeName,
        BigDecimal amount,
        String note,
        LocalDateTime settledAt,
        LocalDateTime createdAt
) {
}
