package com.tripsync.expense.service;

import com.tripsync.expense.dto.CreateExpenseRequest;
import com.tripsync.expense.dto.ExpenseResponse;
import com.tripsync.expense.dto.ExpenseSplitRequest;
import com.tripsync.expense.dto.ExpenseSplitResponse;
import com.tripsync.expense.entity.Expense;
import com.tripsync.expense.entity.ExpenseSplit;
import com.tripsync.expense.repository.ExpenseRepository;
import com.tripsync.expense.repository.ExpenseSplitRepository;
import com.tripsync.notification.entity.NotificationType;
import com.tripsync.notification.service.TripNotificationService;
import com.tripsync.trip.entity.Trip;
import com.tripsync.trip.entity.TripMember;
import com.tripsync.trip.service.TripAccessService;
import com.tripsync.user.entity.User;
import com.tripsync.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Expenses and their splits.
 * Any trip member can add an expense. The payer, the trip owner and EDITORs can change or delete it.
 */
@Service
@RequiredArgsConstructor
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository splitRepository;
    private final UserRepository userRepository;
    private final TripAccessService access;
    private final BalanceService balanceService;
    private final TripNotificationService notificationService;

    @Transactional
    public ExpenseResponse createExpense(Long tripId, String email, CreateExpenseRequest request){
        User actor = access.currentUser(email);
        Trip trip = access.getTrip(tripId);
        access.requireMember(trip, actor);
        User paidBy = resolvePayer(tripId, actor, request.paidById());
        Map<Long, User> splitUsers = validateSplits(tripId, request);

        Expense expense = new Expense();
        expense.setTrip(trip);
        apply(expense, paidBy, request);
        Expense saved = expenseRepository.save(expense);
        List<ExpenseSplit> splits = saveSplits(saved, request, splitUsers);

        balanceService.evict(tripId);
        Set<User> recipients = new LinkedHashSet<>(splitUsers.values());
        recipients.add(paidBy);
        notificationService.notifyUsers(recipients, trip, actor, NotificationType.EXPENSE_ADDED,
                "New expense: " + saved.getTitle(),
                actor.getFullName() + " added \"" + saved.getTitle() + "\" (" + saved.getAmount().toPlainString()
                        + ") to " + trip.getTitle() + ". Split: " + shareOf(splits, recipients));
        return toResponse(saved, splits);
    }

    @Transactional(readOnly = true)
    public List<ExpenseResponse> listExpenses(Long tripId, String email){
        User actor = access.currentUser(email);
        Trip trip = access.getTrip(tripId);
        access.requireMember(trip, actor);
        List<Expense> expenses = expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(tripId);
        if (expenses.isEmpty()) {
            return List.of();
        }
        Map<Long, List<ExpenseSplit>> splitsByExpense = splitRepository
                .findByExpenseIdIn(expenses.stream().map(Expense::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(s -> s.getExpense().getId()));
        return expenses.stream()
                .map(e -> toResponse(e, splitsByExpense.getOrDefault(e.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public ExpenseResponse getExpense(Long tripId, Long expenseId, String email){
        User actor = access.currentUser(email);
        Trip trip = access.getTrip(tripId);
        access.requireMember(trip, actor);
        Expense expense = getExpenseForTrip(tripId, expenseId);
        return toResponse(expense, splitRepository.findByExpenseId(expenseId));
    }

    @Transactional
    public ExpenseResponse updateExpense(Long tripId, Long expenseId, String email, CreateExpenseRequest request){
        User actor = access.currentUser(email);
        Trip trip = access.getTrip(tripId);
        TripMember membership = access.requireMember(trip, actor);
        Expense expense = getExpenseForTrip(tripId, expenseId);
        requireCanModify(trip, membership, expense);

        User paidBy = request.paidById() == null
                ? expense.getPaidBy()
                : resolvePayer(tripId, actor, request.paidById());
        Map<Long, User> splitUsers = validateSplits(tripId, request);
        Set<User> previousParticipants = participants(expense, splitRepository.findByExpenseId(expenseId));

        apply(expense, paidBy, request);
        Expense saved = expenseRepository.save(expense);
        // Remove old splits first (flushed) so the (expense_id, user_id) unique key does not clash.
        splitRepository.deleteByExpenseId(expenseId);
        List<ExpenseSplit> splits = saveSplits(saved, request, splitUsers);

        balanceService.evict(tripId);
        Set<User> recipients = new LinkedHashSet<>(previousParticipants);
        recipients.addAll(splitUsers.values());
        recipients.add(paidBy);
        notificationService.notifyUsers(recipients, trip, actor, NotificationType.EXPENSE_UPDATED,
                "Expense updated: " + saved.getTitle(),
                actor.getFullName() + " updated \"" + saved.getTitle() + "\" (" + saved.getAmount().toPlainString()
                        + ") in " + trip.getTitle() + ".");
        return toResponse(saved, splits);
    }

    @Transactional
    public void deleteExpense(Long tripId, Long expenseId, String email){
        User actor = access.currentUser(email);
        Trip trip = access.getTrip(tripId);
        TripMember membership = access.requireMember(trip, actor);
        Expense expense = getExpenseForTrip(tripId, expenseId);
        requireCanModify(trip, membership, expense);

        Set<User> recipients = participants(expense, splitRepository.findByExpenseId(expenseId));
        String title = expense.getTitle();
        String amount = expense.getAmount().toPlainString();
        splitRepository.deleteByExpenseId(expenseId);
        expenseRepository.deleteById(expenseId);

        balanceService.evict(tripId);
        notificationService.notifyUsers(recipients, trip, actor, NotificationType.EXPENSE_DELETED,
                "Expense deleted: " + title,
                actor.getFullName() + " deleted \"" + title + "\" (" + amount + ") from " + trip.getTitle() + ".");
    }

    private Expense getExpenseForTrip(Long tripId, Long expenseId){
        return expenseRepository.findByIdAndTripId(expenseId, tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found"));
    }

    private void requireCanModify(Trip trip, TripMember membership, Expense expense){
        boolean isPayer = expense.getPaidBy().getId().equals(membership.getUser().getId());
        if (!isPayer && !access.canEdit(trip, membership)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only the payer, the trip owner or an editor can change this expense");
        }
    }

    private User resolvePayer(Long tripId, User actor, Long paidById){
        if (paidById == null || paidById.equals(actor.getId())) {
            return actor;
        }
        if (!access.isMember(tripId, paidById)) {
            throw new IllegalArgumentException("Payer is not a trip member");
        }
        return userRepository.findById(paidById)
                .orElseThrow(() -> new IllegalArgumentException("Payer not found"));
    }

    private Map<Long, User> validateSplits(Long tripId, CreateExpenseRequest request){
        BigDecimal splitTotal = BigDecimal.ZERO;
        Map<Long, User> users = new LinkedHashMap<>();
        for (ExpenseSplitRequest split: request.splits()){
            if (split.shareAmount().signum()<0){
                throw new IllegalArgumentException("Split amount cannot be negative");
            }
            if (users.containsKey(split.userId())){
                throw new IllegalArgumentException("Duplicate user in expense splits");
            }
            if (!access.isMember(tripId, split.userId())){
                throw new IllegalArgumentException("Split user is not a trip member");
            }
            User user = userRepository.findById(split.userId())
                    .orElseThrow(()-> new IllegalArgumentException("Split user not found"));
            users.put(split.userId(), user);
            splitTotal = splitTotal.add(split.shareAmount());
        }
        if (splitTotal.compareTo(request.amount())!=0){
            throw new IllegalArgumentException("Split total must equal expense amount");
        }
        return users;
    }

    private void apply(Expense expense, User paidBy, CreateExpenseRequest request){
        expense.setPaidBy(paidBy);
        expense.setTitle(request.title().trim());
        expense.setDescription(request.description());
        expense.setCategory(request.category());
        expense.setAmount(request.amount());
        expense.setExpenseDate(request.expenseDate());
    }

    private List<ExpenseSplit> saveSplits(Expense expense, CreateExpenseRequest request, Map<Long, User> users){
        List<ExpenseSplit> saved = new ArrayList<>();
        for (ExpenseSplitRequest split: request.splits()){
            ExpenseSplit expenseSplit = new ExpenseSplit();
            expenseSplit.setExpense(expense);
            expenseSplit.setUser(users.get(split.userId()));
            expenseSplit.setShareAmount(split.shareAmount());
            saved.add(splitRepository.save(expenseSplit));
        }
        return saved;
    }

    private Set<User> participants(Expense expense, List<ExpenseSplit> splits){
        Set<User> users = new LinkedHashSet<>();
        users.add(expense.getPaidBy());
        splits.forEach(s -> users.add(s.getUser()));
        return users;
    }

    private String shareOf(List<ExpenseSplit> splits, Set<User> recipients){
        // Message is the same for all recipients, so summarise the split instead of one person's share.
        return splits.stream()
                .map(s -> s.getUser().getFullName() + " " + s.getShareAmount().toPlainString())
                .collect(Collectors.joining(", "));
    }

    private ExpenseResponse toResponse(Expense expense, List<ExpenseSplit> splits){
        return new ExpenseResponse(
                expense.getId(),
                expense.getTrip().getId(),
                expense.getTitle(),
                expense.getDescription(),
                expense.getCategory(),
                expense.getAmount(),
                expense.getExpenseDate(),
                expense.getPaidBy().getId(),
                expense.getPaidBy().getFullName(),
                splits.stream()
                        .map(s -> new ExpenseSplitResponse(s.getUser().getId(), s.getUser().getFullName(), s.getShareAmount()))
                        .toList(),
                expense.getCreatedAt(),
                expense.getUpdatedAt()
        );
    }
}
