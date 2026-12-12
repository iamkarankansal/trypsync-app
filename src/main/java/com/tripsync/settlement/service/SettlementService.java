package com.tripsync.settlement.service;

import com.tripsync.expense.service.BalanceService;
import com.tripsync.notification.entity.NotificationType;
import com.tripsync.notification.service.TripNotificationService;
import com.tripsync.settlement.dto.CreateSettlementRequest;
import com.tripsync.settlement.dto.SettlementResponse;
import com.tripsync.settlement.entity.Settlement;
import com.tripsync.settlement.repository.SettlementRepository;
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

import java.time.LocalDateTime;
import java.util.List;

/**
 * A settlement records that the authenticated user (payer) paid another member (payee).
 * The payer, the payee or the trip owner can delete one that was recorded by mistake.
 */
@Service
@RequiredArgsConstructor
public class SettlementService {
    private final SettlementRepository settlementRepository;
    private final UserRepository userRepository;
    private final TripAccessService access;
    private final BalanceService balanceService;
    private final TripNotificationService notificationService;

    @Transactional
    public SettlementResponse createSettlement(Long tripId, String email, CreateSettlementRequest request){
        User payer = access.currentUser(email);
        Trip trip = access.getTrip(tripId);
        access.requireMember(trip, payer);
        if (payer.getId().equals(request.payeeId())){
            throw new IllegalArgumentException("Payer and payee cannot be same user");
        }
        if (!access.isMember(tripId, request.payeeId())){
            throw new IllegalArgumentException("Payee is not a member of this trip");
        }
        User payee = userRepository.findById(request.payeeId())
                .orElseThrow(()-> new IllegalArgumentException("Payee not found"));

        Settlement settlement = new Settlement();
        settlement.setTrip(trip);
        settlement.setPayer(payer);
        settlement.setPayee(payee);
        settlement.setAmount(request.amount());
        settlement.setNote(request.note());
        settlement.setSettleAt(LocalDateTime.now());
        Settlement saved = settlementRepository.save(settlement);

        balanceService.evict(tripId);
        notificationService.createNotification(payee, trip, NotificationType.SETTLEMENT_RECORDED,
                "Payment recorded",
                payer.getFullName() + " recorded a payment of " + request.amount().toPlainString()
                        + " to you for " + trip.getTitle() + ".");
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<SettlementResponse> listSettlements(Long tripId, String email){
        User user = access.currentUser(email);
        Trip trip = access.getTrip(tripId);
        access.requireMember(trip, user);
        return settlementRepository.findByTripIdOrderBySettleAtDesc(tripId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public void deleteSettlement(Long tripId, Long settlementId, String email){
        User user = access.currentUser(email);
        Trip trip = access.getTrip(tripId);
        TripMember membership = access.requireMember(trip, user);
        Settlement settlement = settlementRepository.findByIdAndTripId(settlementId, tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Settlement not found"));
        boolean involved = settlement.getPayer().getId().equals(user.getId())
                || settlement.getPayee().getId().equals(user.getId());
        if (!involved && !access.isOwner(trip, membership.getUser())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only the payer, the payee or the trip owner can delete this settlement");
        }
        User other = settlement.getPayer().getId().equals(user.getId()) ? settlement.getPayee() : settlement.getPayer();
        String amount = settlement.getAmount().toPlainString();
        settlementRepository.delete(settlement);

        balanceService.evict(tripId);
        notificationService.notifyUsers(List.of(other), trip, user, NotificationType.SETTLEMENT_DELETED,
                "Payment removed",
                user.getFullName() + " removed a recorded payment of " + amount + " in " + trip.getTitle() + ".");
    }

    private SettlementResponse toResponse(Settlement settlement){
        return new SettlementResponse(
                settlement.getId(),
                settlement.getTrip().getId(),
                settlement.getPayer().getId(),
                settlement.getPayer().getFullName(),
                settlement.getPayee().getId(),
                settlement.getPayee().getFullName(),
                settlement.getAmount(),
                settlement.getNote(),
                settlement.getSettleAt(),
                settlement.getCreatedAt()
        );
    }
}
