package com.tripsync.trip.service;

import com.tripsync.common.exception.ResourceNotFoundException;
import com.tripsync.document.entity.TripDocument;
import com.tripsync.document.repository.TripDocumentRepository;
import com.tripsync.document.service.DocumentStorageService;
import com.tripsync.expense.repository.ExpenseRepository;
import com.tripsync.expense.repository.ExpenseSplitRepository;
import com.tripsync.expense.service.BalanceService;
import com.tripsync.invitation.repository.TripInvitationRepository;
import com.tripsync.itinerary.repository.ActivityRepository;
import com.tripsync.itinerary.repository.ItineraryRepository;
import com.tripsync.notification.entity.NotificationType;
import com.tripsync.notification.repository.TripNotificationRepository;
import com.tripsync.notification.service.TripNotificationService;
import com.tripsync.settlement.repository.SettlementRepository;
import com.tripsync.trip.dto.*;
import com.tripsync.trip.entity.Trip;
import com.tripsync.trip.entity.TripMember;
import com.tripsync.trip.entity.TripMemberRole;
import com.tripsync.trip.repository.TripMemberRepository;
import com.tripsync.trip.repository.TripRepository;
import com.tripsync.user.entity.User;
import com.tripsync.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class TripService {
    private static final Logger log = LoggerFactory.getLogger(TripService.class);

    private final UserRepository userRepository;
    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final TripNotificationRepository notificationRepository;
    private final TripDocumentRepository documentRepository;
    private final DocumentStorageService documentStorageService;
    private final SettlementRepository settlementRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final ExpenseRepository expenseRepository;
    private final ActivityRepository activityRepository;
    private final ItineraryRepository itineraryRepository;
    private final TripInvitationRepository invitationRepository;
    private final BalanceService balanceService;
    private final TripNotificationService notificationService;

    public TripResponse createTrip(String authenticatedEmail, CreateTripRequest request){
        validateDates(request.startDate(),request.endDate());

        User owner = getUserByEmail(authenticatedEmail);
        Trip trip = new Trip();
        trip.setTitle(request.title().trim());
        trip.setDescription(request.description());
        trip.setDestination(request.destination().trim());
        trip.setStartDate(request.startDate());
        trip.setEndDate(request.endDate());
        trip.setBudget(request.budget());
        trip.setOwner(owner);
        Trip savedTrip = tripRepository.save(trip);

        TripMember ownerMembership = new TripMember();
        ownerMembership.setTrip(savedTrip);
        ownerMembership.setUser(owner);
        ownerMembership.setRole(TripMemberRole.OWNER);
        ownerMembership.setJoinedAt(LocalDateTime.now());
        tripMemberRepository.save(ownerMembership);
        return toTripResponse(savedTrip, TripMemberRole.OWNER);
    }

    /** Trips the user belongs to, soonest start date first. */
    @Transactional(readOnly = true)
    public List<TripResponse> getMyTrips(String authenticatedEmail){
        User user = getUserByEmail(authenticatedEmail);
        List<TripMember> memberships = tripMemberRepository.findByUser_Id(user.getId());
        return memberships.stream()
                .sorted(Comparator.comparing((TripMember m) -> m.getTrip().getStartDate())
                        .thenComparing(m -> m.getTrip().getId()))
                .map(m -> toTripResponse(m.getTrip(), m.getRole()))
                .toList();
    }

    @Transactional(readOnly = true)
    public TripResponse getTripById(Long tripId, String authenticatedEmail){
        User user = getUserByEmail(authenticatedEmail);
        Trip trip = getTrip(tripId);
        TripMember membership = requireMembership(trip.getId(),user.getId());
        return toTripResponse(trip, membership.getRole());
    }

    public TripResponse updateTrip(Long tripId, String authenticatedEmail, UpdateTripRequest request){
        validateDates(request.startDate(),request.endDate());
        User user = getUserByEmail(authenticatedEmail);
        Trip trip = getTrip(tripId);
        requireOwnership(trip,user);
        trip.setTitle(request.title().trim());
        trip.setDescription(request.description());
        trip.setDestination(request.destination().trim());
        trip.setStartDate(request.startDate());
        trip.setEndDate(request.endDate());
        if (request.budget() != null) {
            trip.setBudget(request.budget());
        }
        if (request.status() != null) {
            trip.setStatus(request.status());
        }
        return toTripResponse(tripRepository.save(trip), TripMemberRole.OWNER);
    }

    /** Deletes the trip and everything that belongs to it (members, plans, money, documents, notifications). */
    public void deleteTrip(Long tripId,String authenticatedEmail){
        User user = getUserByEmail(authenticatedEmail);
        Trip trip = getTrip(tripId);
        requireOwnership(trip,user);

        List<String> storageKeys = documentRepository.findAllByTrip_IdOrderByCreatedAtDesc(tripId).stream()
                .map(TripDocument::getStorageKey)
                .toList();
        notificationRepository.deleteByTripId(tripId);
        documentRepository.deleteAll(documentRepository.findAllByTrip_IdOrderByCreatedAtDesc(tripId));
        documentRepository.flush();
        settlementRepository.deleteByTripId(tripId);
        expenseSplitRepository.deleteByTripId(tripId);
        expenseRepository.deleteByTripId(tripId);
        activityRepository.deleteByTripId(tripId);
        itineraryRepository.deleteByTripId(tripId);
        invitationRepository.deleteByTripId(tripId);
        tripMemberRepository.deleteByTripId(tripId);
        tripRepository.delete(trip);
        balanceService.evict(tripId);

        // Remove stored files only once the database delete has committed.
        Runnable deleteFiles = () -> storageKeys.forEach(key -> {
            try {
                documentStorageService.delete(key);
            } catch (RuntimeException exception) {
                log.warn("Could not delete stored document {}: {}", key, exception.getMessage());
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deleteFiles.run();
                }
            });
        } else {
            deleteFiles.run();
        }
    }

    @Transactional(readOnly = true)
    public List<TripMemberResponse> getMembers(Long tripId, String authenticatedEmail){
        User user = getUserByEmail(authenticatedEmail);
        getTrip(tripId);
        requireMembership(tripId,user.getId());
        return tripMemberRepository.findByTrip_Id(tripId)
                .stream()
                .map(this::toMemberResponse)
                .toList();
    }

    public TripMemberResponse updateMemberRole(Long tripId, Long targetUserId, String authenticatedEmail, UpdateMemberRoleRequest request){
        User actor =getUserByEmail(authenticatedEmail);
        Trip trip = getTrip(tripId);
        requireOwnership(trip,actor);
        if (request.role()==TripMemberRole.OWNER){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"OWNER role cannot be assigned through this endpoint");
        }
        TripMember target = tripMemberRepository.findByTrip_IdAndUser_Id(tripId,targetUserId)
                .orElseThrow(()-> new ResourceNotFoundException("Trip member not found"));
        if (target.getRole()==TripMemberRole.OWNER){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"The owner role cannot be changed here");
        }
        target.setRole(request.role());
        TripMember saved = tripMemberRepository.save(target);
        return  toMemberResponse(saved);
    }

    /** The owner can remove any non-owner member; any non-owner member can remove themselves (leave). */
    public void removeMember(Long tripId,Long targetUserId,String authenticatedEmail){
        User actor = getUserByEmail(authenticatedEmail);
        Trip trip = getTrip(tripId);
        boolean leaving = actor.getId().equals(targetUserId);
        if (!leaving) {
            requireOwnership(trip,actor);
        }
        TripMember target = tripMemberRepository.findByTrip_IdAndUser_Id(tripId,targetUserId)
                .orElseThrow(()->new ResourceNotFoundException("Trip member not found"));
        if (target.getRole()==TripMemberRole.OWNER){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Trip owner cannot be removed");
        }
        User removedUser = target.getUser();
        tripMemberRepository.delete(target);
        balanceService.evict(tripId);
        if (leaving) {
            notificationService.createNotification(trip.getOwner(), trip, NotificationType.MEMBER_REMOVED,
                    "Member left", removedUser.getFullName() + " left the trip: " + trip.getTitle());
        } else {
            notificationService.createNotification(removedUser, trip, NotificationType.MEMBER_REMOVED,
                    "Removed from trip", "You were removed from the trip: " + trip.getTitle());
        }
    }

    private Trip getTrip(Long tripId){
        return tripRepository.findById(tripId)
                .orElseThrow(()->new ResourceNotFoundException("Trip not found with id: "+tripId));
    }
    private User getUserByEmail(String email){
        return userRepository.findByEmail(email)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Authenticated user not found"));
    }
    private TripMember requireMembership(Long tripId,Long userId){
        return tripMemberRepository.findByTrip_IdAndUser_Id(tripId,userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,"You are not a member of this trip"));
    }

    private TripResponse toTripResponse(Trip trip, TripMemberRole myRole){
        return new TripResponse(
                trip.getId(),
                trip.getTitle(),
                trip.getDescription(),
                trip.getDestination(),
                trip.getStartDate(),
                trip.getEndDate(),
                trip.getOwner().getId(),
                trip.getOwner().getFullName(),
                trip.getStatus(),
                trip.getBudget(),
                myRole
        );
    }

    private void requireOwnership(Trip trip,User user){
        boolean isOwner = trip.getOwner().getId().equals(user.getId());
        if (!isOwner){
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Only the trip owner can perform this action");
        }
    }

    private TripMemberResponse toMemberResponse(TripMember member){
        return new TripMemberResponse(
                member.getUser().getId(),
                member.getUser().getFullName(),
                member.getUser().getEmail(),
                member.getRole(),
                member.getJoinedAt()
        );
    }

    private void validateDates(LocalDate startDate, LocalDate endDate){
        if (endDate.isBefore(startDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"End date cannot be before start date");
        }
    }
}
