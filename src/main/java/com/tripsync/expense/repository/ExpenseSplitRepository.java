package com.tripsync.expense.repository;

import com.tripsync.expense.entity.ExpenseSplit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ExpenseSplitRepository extends JpaRepository<ExpenseSplit,Long> {

    List<ExpenseSplit> findByExpenseId(Long expenseId);
    List<ExpenseSplit> findByExpenseIdIn(Collection<Long> expenseIds);
    List<ExpenseSplit> findByUserId(Long userId);
    List<ExpenseSplit> findByExpenseTripId(Long tripId);
    List<ExpenseSplit> findByExpenseTripIdAndUserId(Long tripId,Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ExpenseSplit s where s.expense.id = :expenseId")
    void deleteByExpenseId(@Param("expenseId") Long expenseId);

    @Modifying
    @Query("delete from ExpenseSplit s where s.expense.id in (select e.id from Expense e where e.trip.id = :tripId)")
    void deleteByTripId(@Param("tripId") Long tripId);
}
