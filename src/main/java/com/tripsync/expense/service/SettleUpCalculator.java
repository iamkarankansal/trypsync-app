package com.tripsync.expense.service;

import com.tripsync.expense.dto.MemberBalanceResponse;
import com.tripsync.expense.dto.SettlementSuggestion;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Greedy "who pays whom" calculation: repeatedly matches the largest debtor with the largest creditor.
 * Produces at most (members - 1) payments and settles every balance to zero.
 */
public final class SettleUpCalculator {
    private SettleUpCalculator() {
    }

    public static List<SettlementSuggestion> suggest(List<MemberBalanceResponse> balances) {
        List<Party> creditors = new ArrayList<>();
        List<Party> debtors = new ArrayList<>();
        for (MemberBalanceResponse balance : balances) {
            BigDecimal net = balance.netBalance().setScale(2, RoundingMode.HALF_UP);
            if (net.signum() > 0) {
                creditors.add(new Party(balance.userId(), balance.fullName(), net));
            } else if (net.signum() < 0) {
                debtors.add(new Party(balance.userId(), balance.fullName(), net.negate()));
            }
        }
        Comparator<Party> largestFirst = Comparator.comparing((Party p) -> p.remaining).reversed()
                .thenComparing(p -> p.userId);
        List<SettlementSuggestion> result = new ArrayList<>();
        while (!creditors.isEmpty() && !debtors.isEmpty()) {
            creditors.sort(largestFirst);
            debtors.sort(largestFirst);
            Party creditor = creditors.getFirst();
            Party debtor = debtors.getFirst();
            BigDecimal amount = creditor.remaining.min(debtor.remaining);
            result.add(new SettlementSuggestion(debtor.userId, debtor.name, creditor.userId, creditor.name, amount));
            creditor.remaining = creditor.remaining.subtract(amount);
            debtor.remaining = debtor.remaining.subtract(amount);
            if (creditor.remaining.signum() == 0) {
                creditors.removeFirst();
            }
            if (debtor.remaining.signum() == 0) {
                debtors.removeFirst();
            }
        }
        return result;
    }

    private static final class Party {
        final Long userId;
        final String name;
        BigDecimal remaining;

        Party(Long userId, String name, BigDecimal remaining) {
            this.userId = userId;
            this.name = name;
            this.remaining = remaining;
        }
    }
}
