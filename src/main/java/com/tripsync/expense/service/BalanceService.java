package com.tripsync.expense.service;

import com.tripsync.config.CacheConfig;
import com.tripsync.expense.dto.MemberBalanceResponse;
import com.tripsync.expense.entity.Expense;
import com.tripsync.expense.entity.ExpenseSplit;
import com.tripsync.expense.repository.ExpenseRepository;
import com.tripsync.expense.repository.ExpenseSplitRepository;
import com.tripsync.settlement.entity.Settlement;
import com.tripsync.settlement.repository.SettlementRepository;
import com.tripsync.trip.entity.TripMember;
import com.tripsync.trip.repository.TripMemberRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class BalanceService {
    private final TripMemberRepository tripMemberRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository splitRepository;
    private final SettlementRepository settlementRepository;
    private final CacheManager cacheManager;
    private static final Logger log = LoggerFactory.getLogger(BalanceService.class);

    /**
     * Balances for every current member of the trip. Cached per trip (Redis by default);
     * callers must check trip access before calling this.
     */
    @Cacheable(cacheNames = CacheConfig.TRIP_BALANCES, key = "#tripId")
    @Transactional(readOnly = true)
    public List<MemberBalanceResponse> getBalances(Long tripId){
        List<TripMember> members = tripMemberRepository.findByTrip_Id(tripId);
        List<Expense> expenses = expenseRepository.findByTripIdOrderByExpenseDateDesc(tripId);
        List<ExpenseSplit> splits = splitRepository.findByExpenseTripId(tripId);
        List<Settlement> settlements = settlementRepository.findByTripIdOrderBySettleAtDesc(tripId);
        List<MemberBalanceResponse> results = new ArrayList<>();
        for (TripMember member:members){
            Long userId = member.getUser().getId();
            BigDecimal totalPaid = expenses.stream()
                    .filter(e->e.getPaidBy().getId().equals(userId))
                    .map(Expense::getAmount)
                    .reduce(BigDecimal.ZERO,BigDecimal::add);

            BigDecimal totalShare = splits.stream()
                    .filter(s->s.getUser().getId().equals(userId))
                    .map(ExpenseSplit::getShareAmount)
                    .reduce(BigDecimal.ZERO,BigDecimal::add);

            BigDecimal settlementsSent = settlements.stream()
                    .filter(s-> s.getPayer().getId().equals(userId))
                    .map(Settlement::getAmount)
                    .reduce(BigDecimal.ZERO,BigDecimal::add);

            BigDecimal settlementReceived = settlements.stream()
                    .filter(s-> s.getPayee().getId().equals(userId))
                    .map(Settlement::getAmount)
                    .reduce(BigDecimal.ZERO,BigDecimal::add);
            //Net Balance = Paid Amount - Share Amount + Settlements Sent - Settlements Received
            BigDecimal netBalance = totalPaid
                    .subtract(totalShare)
                    .add(settlementsSent)
                    .subtract(settlementReceived);
            results.add(new MemberBalanceResponse(
                    userId,
                    member.getUser().getFullName(),
                    totalPaid,
                    totalShare,
                    settlementsSent,
                    settlementReceived,
                    netBalance
            ));
        }
        return List.copyOf(results);
    }

    /**
     * Drops the cached balances of a trip. Inside a transaction the eviction runs after commit,
     * so a concurrent read cannot re-cache the old numbers.
     */
    public void evict(Long tripId){
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evictNow(tripId);
                }
            });
        } else {
            evictNow(tripId);
        }
    }

    private void evictNow(Long tripId){
        try {
            Cache cache = cacheManager.getCache(CacheConfig.TRIP_BALANCES);
            if (cache != null) {
                cache.evict(tripId);
            }
        } catch (RuntimeException exception) {
            log.warn("Could not evict cached balances for trip {}: {}", tripId, exception.getMessage());
        }
    }
}
