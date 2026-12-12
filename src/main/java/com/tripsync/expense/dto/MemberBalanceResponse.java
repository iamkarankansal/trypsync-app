package com.tripsync.expense.dto;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * netBalance > 0 means the member is owed money; netBalance < 0 means the member owes money.
 * netBalance = totalPaid - totalShare + settlementsSent - settlementsReceived.
 */
public record MemberBalanceResponse(
        Long userId,
        String fullName,
        BigDecimal totalPaid,
        BigDecimal totalShare,
        BigDecimal settlementsSent,
        BigDecimal settlementsReceived,
        BigDecimal netBalance
) implements Serializable {
}
