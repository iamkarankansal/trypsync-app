package com.tripsync.expense.controller;

import com.tripsync.expense.dto.CreateExpenseRequest;
import com.tripsync.expense.dto.ExpenseResponse;
import com.tripsync.expense.dto.MemberBalanceResponse;
import com.tripsync.expense.dto.SettlementSuggestion;
import com.tripsync.expense.service.BalanceService;
import com.tripsync.expense.service.ExpenseService;
import com.tripsync.expense.service.SettleUpCalculator;
import com.tripsync.trip.entity.Trip;
import com.tripsync.trip.service.TripAccessService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/trips/{tripId}")
public class ExpenseController {
    private final ExpenseService expenseService;
    private final BalanceService balanceService;
    private final TripAccessService access;

    @PostMapping("/expenses")
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseResponse createExpense(@PathVariable Long tripId,
                                         @Valid @RequestBody CreateExpenseRequest request,
                                         Authentication authentication){
        return expenseService.createExpense(tripId, authentication.getName(), request);
    }

    @GetMapping("/expenses")
    public List<ExpenseResponse> listExpenses(@PathVariable Long tripId, Authentication authentication){
        return expenseService.listExpenses(tripId, authentication.getName());
    }

    @GetMapping("/expenses/{expenseId}")
    public ExpenseResponse getExpense(@PathVariable Long tripId, @PathVariable Long expenseId,
                                      Authentication authentication){
        return expenseService.getExpense(tripId, expenseId, authentication.getName());
    }

    @PutMapping("/expenses/{expenseId}")
    public ExpenseResponse updateExpense(@PathVariable Long tripId, @PathVariable Long expenseId,
                                         @Valid @RequestBody CreateExpenseRequest request,
                                         Authentication authentication){
        return expenseService.updateExpense(tripId, expenseId, authentication.getName(), request);
    }

    @DeleteMapping("/expenses/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteExpense(@PathVariable Long tripId, @PathVariable Long expenseId,
                              Authentication authentication){
        expenseService.deleteExpense(tripId, expenseId, authentication.getName());
    }

    @GetMapping("/balances")
    public List<MemberBalanceResponse> getBalances(@PathVariable Long tripId, Authentication authentication){
        requireMember(tripId, authentication);
        return balanceService.getBalances(tripId);
    }

    /** Suggested payments that would bring every balance to zero. */
    @GetMapping("/balances/settle-up")
    public List<SettlementSuggestion> getSettleUpSuggestions(@PathVariable Long tripId, Authentication authentication){
        requireMember(tripId, authentication);
        return SettleUpCalculator.suggest(balanceService.getBalances(tripId));
    }

    private void requireMember(Long tripId, Authentication authentication){
        Trip trip = access.getTrip(tripId);
        access.requireMember(trip, access.currentUser(authentication.getName()));
    }
}
