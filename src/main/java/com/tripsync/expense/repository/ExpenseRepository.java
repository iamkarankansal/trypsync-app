package com.tripsync.expense.repository;

import com.tripsync.expense.entity.Expense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ExpenseRepository extends JpaRepository<Expense,Long> {
    List<Expense> findByTripIdOrderByExpenseDateDesc(Long tripId);
    List<Expense> findByTripIdOrderByExpenseDateDescIdDesc(Long tripId);
    Optional<Expense> findByIdAndTripId(Long id, Long tripId);
    List<Expense> findByPaidByIdAndTripId(Long userId, Long tripId);

    @Modifying
    @Query("delete from Expense e where e.trip.id = :tripId")
    void deleteByTripId(@Param("tripId") Long tripId);
}
