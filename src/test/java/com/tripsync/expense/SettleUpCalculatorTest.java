package com.tripsync.expense;

import com.tripsync.expense.dto.MemberBalanceResponse;
import com.tripsync.expense.dto.SettlementSuggestion;
import com.tripsync.expense.service.SettleUpCalculator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SettleUpCalculatorTest {

    private static MemberBalanceResponse balance(long id, String name, String net) {
        BigDecimal zero = BigDecimal.ZERO;
        return new MemberBalanceResponse(id, name, zero, zero, zero, zero, new BigDecimal(net));
    }

    @Test
    void settledTripNeedsNoPayments() {
        assertThat(SettleUpCalculator.suggest(List.of(balance(1, "A", "0.00"), balance(2, "B", "0")))).isEmpty();
    }

    @Test
    void oneDebtorPaysOneCreditor() {
        List<SettlementSuggestion> result = SettleUpCalculator.suggest(List.of(
                balance(1, "A", "50.00"), balance(2, "B", "-50.00")));
        assertThat(result).containsExactly(
                new SettlementSuggestion(2L, "B", 1L, "A", new BigDecimal("50.00")));
    }

    @Test
    void everyBalanceEndsAtZeroWithFewPayments() {
        List<MemberBalanceResponse> balances = List.of(
                balance(1, "A", "90.00"),
                balance(2, "B", "-30.00"),
                balance(3, "C", "-45.50"),
                balance(4, "D", "-14.50"));
        List<SettlementSuggestion> result = SettleUpCalculator.suggest(balances);

        assertThat(result).hasSizeLessThanOrEqualTo(balances.size() - 1);
        for (MemberBalanceResponse b : balances) {
            BigDecimal received = result.stream().filter(s -> s.toUserId().equals(b.userId()))
                    .map(SettlementSuggestion::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal paid = result.stream().filter(s -> s.fromUserId().equals(b.userId()))
                    .map(SettlementSuggestion::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            // Paying a debt raises your net balance; receiving lowers it. Everyone should end at zero.
            assertThat(b.netBalance().add(paid).subtract(received)).isEqualByComparingTo("0");
        }
        assertThat(result).allSatisfy(s -> assertThat(s.amount()).isPositive());
    }

    @Test
    void multipleCreditorsAndDebtors() {
        List<SettlementSuggestion> result = SettleUpCalculator.suggest(List.of(
                balance(1, "A", "40"), balance(2, "B", "20"), balance(3, "C", "-35"), balance(4, "D", "-25")));
        BigDecimal total = result.stream().map(SettlementSuggestion::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(total).isEqualByComparingTo("60");
        assertThat(result).hasSizeLessThanOrEqualTo(3);
    }
}
