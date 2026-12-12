package com.tripsync.invitation.service;

import com.tripsync.invitation.dto.InvitationResponse;
import com.tripsync.invitation.dto.InviteMemberRequest;
import com.tripsync.invitation.entity.InvitationStatus;
import com.tripsync.invitation.entity.TripInvitation;
import com.tripsync.invitation.repository.TripInvitationRepository;
import com.tripsync.expense.service.BalanceService;
import com.tripsync.notification.entity.NotificationType;
import com.tripsync.notification.service.TripNotificationService;
import com.tripsync.trip.entity.Trip;
import com.tripsync.trip.entity.TripMember;
import com.tripsync.trip.entity.TripMemberRole;
import com.tripsync.trip.repository.TripMemberRepository;
import com.tripsync.trip.repository.TripRepository;
import com.tripsync.user.entity.User;
import com.tripsync.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TripInvitationService {
    private final TripInvitationRepository tripInvitationRepository;
    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final UserRepository userRepository;
    private final InvitationEmailService emailService;
    private final TripNotificationService notificationService;
    private final BalanceService balanceService;

    @Value("${app.invitation.expiration-hours:48}")
    private int expirationHours;
    private final SecureRandom secureRandom = new SecureRandom();

    @Transactional
    public InvitationResponse inviteMember(Long tripId, InviteMemberRequest request, String authenticatedEmail){
        User inviter = getUser(authenticatedEmail);
        Trip trip = getTrip(tripId);
        requireOwner(trip, inviter, "Only the trip owner can invite members");
        String inviteeEmail = request.email().trim().toLowerCase(java.util.Locale.ROOT);
        if (inviteeEmail.equalsIgnoreCase(inviter.getEmail())){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"You cannot invite yourself");
        }
        if (request.role()== TripMemberRole.OWNER){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"OWNER role cannot be assigned through an invitation");
        }
        User existingUser = userRepository.findByEmail(inviteeEmail)
                .orElse(null);
        if (existingUser!=null&&tripMemberRepository.existsByTrip_IdAndUser_Id(tripId,existingUser.getId())){
            throw new ResponseStatusException(HttpStatus.CONFLICT,"User is already a member of this trip");
        }
        expireStalePending(tripId, inviteeEmail);
        boolean pendingInvitation = tripInvitationRepository.existsByTrip_IdAndInviteeEmailIgnoreCaseAndStatus(tripId,inviteeEmail, InvitationStatus.PENDING);
        if (pendingInvitation){
            throw new ResponseStatusException(HttpStatus.CONFLICT,"A pending invitation already exists for this email");
        }
        String rawToken = generateToken();
        TripInvitation invitation = new TripInvitation();
        invitation.setTrip(trip);
        invitation.setInvitedBy(inviter);
        invitation.setInviteeEmail(inviteeEmail);
        invitation.setProposedRole(request.role());
        invitation.setStatus(InvitationStatus.PENDING);
        invitation.setExpiresAt(LocalDateTime.now().plusHours(expirationHours));
        invitation.setTokenHash(hashToken(rawToken));
        TripInvitation savedInvitation = tripInvitationRepository.save(invitation);
        boolean emailSent = emailService.sendInvitation(inviteeEmail,trip.getTitle(),rawToken);
        if (existingUser!=null){
            notificationService.createNotification(existingUser,
                    trip,
                    NotificationType.INVITATION_RECEIVED,
                    "New trip invitation",
                    inviter.getFullName() + " invited you to join the trip: "+trip.getTitle());
        }
        return toResponse(savedInvitation, emailSent);
    }

    /** Invitations waiting for the authenticated user (matched by email), newest first. */
    @Transactional(readOnly = true)
    public List<InvitationResponse> getMyPendingInvitations(String authenticatedEmail){
        User user = getUser(authenticatedEmail);
        LocalDateTime now = LocalDateTime.now();
        return tripInvitationRepository
                .findByInviteeEmailIgnoreCaseAndStatusOrderByCreatedAtDesc(user.getEmail(), InvitationStatus.PENDING)
                .stream()
                .filter(invitation -> invitation.getExpiresAt().isAfter(now))
                .map(invitation -> toResponse(invitation, null))
                .toList();
    }

    /** All invitations of a trip (any status). Owner only. */
    @Transactional(readOnly = true)
    public List<InvitationResponse> getTripInvitations(Long tripId, String authenticatedEmail){
        User user = getUser(authenticatedEmail);
        Trip trip = getTrip(tripId);
        requireOwner(trip, user, "Only the trip owner can view invitations");
        LocalDateTime now = LocalDateTime.now();
        return tripInvitationRepository.findByTripIdOrderByCreatedAtDesc(tripId).stream()
                .map(invitation -> toResponse(invitation, null, effectiveStatus(invitation, now)))
                .toList();
    }

    @Transactional
    public InvitationResponse cancelInvitation(Long tripId, Long invitationId, String authenticatedEmail){
        User user = getUser(authenticatedEmail);
        Trip trip = getTrip(tripId);
        requireOwner(trip, user, "Only the trip owner can cancel invitations");
        TripInvitation invitation = tripInvitationRepository.findByIdAndTripId(invitationId, tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found"));
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invitation has already been processed");
        }
        invitation.setStatus(InvitationStatus.CANCELLED);
        return toResponse(tripInvitationRepository.save(invitation), null);
    }

    /**
     * Accepts by the raw token from the email link.
     * expectedTripId is optional; when given, a token for another trip is rejected with 400 before anything changes.
     */
    @Transactional
    public InvitationResponse acceptInvitation(String  token, String authenticatedEmail, Long expectedTripId){
        User user = getUser(authenticatedEmail);
        TripInvitation invitation = getInvitationByToken(token);
        requireTrip(invitation, expectedTripId);
        return accept(invitation, user);
    }

    @Transactional
    public InvitationResponse rejectInvitation(String  token, String authenticatedEmail, Long expectedTripId){
        User user = getUser(authenticatedEmail);
        TripInvitation invitation = getInvitationByToken(token);
        requireTrip(invitation, expectedTripId);
        return reject(invitation, user);
    }

    /** In-app accept for an invitation listed by GET /api/invitations/me. */
    @Transactional
    public InvitationResponse acceptInvitationById(Long invitationId, String authenticatedEmail){
        User user = getUser(authenticatedEmail);
        return accept(getInvitationForInvitee(invitationId, user), user);
    }

    @Transactional
    public InvitationResponse rejectInvitationById(Long invitationId, String authenticatedEmail){
        User user = getUser(authenticatedEmail);
        return reject(getInvitationForInvitee(invitationId, user), user);
    }

    private InvitationResponse accept(TripInvitation invitation, User user){
        validateInvitation(invitation,user);
        Trip trip = invitation.getTrip();
        if (tripMemberRepository.existsByTrip_IdAndUser_Id(trip.getId(),user.getId())){
            throw new ResponseStatusException(HttpStatus.CONFLICT,"You are already a member of this trip");
        }
        TripMember member = new TripMember();
        member.setTrip(trip);
        member.setUser(user);
        member.setRole(invitation.getProposedRole());
        member.setJoinedAt(LocalDateTime.now());
        tripMemberRepository.save(member);
        invitation.setStatus(InvitationStatus.ACCEPTED);
        TripInvitation savedInvitation= tripInvitationRepository.save(invitation);
        balanceService.evict(trip.getId());
        notificationService.createNotification(
                trip.getOwner(),
                trip,
                NotificationType.INVITATION_ACCEPTED,
                "Invitation accepted",
                user.getFullName() + " accepted the invitation for trip: "+trip.getTitle()
        );
        return toResponse(savedInvitation, null);
    }

    private InvitationResponse reject(TripInvitation invitation, User user){
        validateInvitation(invitation,user);
        invitation.setStatus(InvitationStatus.REJECTED);
        Trip trip = invitation.getTrip();
        TripInvitation savedInvitation= tripInvitationRepository.save(invitation);
        notificationService.createNotification(
                trip.getOwner(),
                trip,
                NotificationType.INVITATION_REJECTED,
                "Invitation declined",
                user.getFullName() + " declined the invitation for trip: "+trip.getTitle()
        );
        return toResponse(savedInvitation, null);
    }

    private void expireStalePending(Long tripId, String inviteeEmail){
        LocalDateTime now = LocalDateTime.now();
        tripInvitationRepository.findByTripIdOrderByCreatedAtDesc(tripId).stream()
                .filter(i -> i.getStatus() == InvitationStatus.PENDING)
                .filter(i -> i.getInviteeEmail().equalsIgnoreCase(inviteeEmail))
                .filter(i -> !i.getExpiresAt().isAfter(now))
                .forEach(i -> {
                    i.setStatus(InvitationStatus.EXPIRED);
                    tripInvitationRepository.save(i);
                });
    }

    private InvitationStatus effectiveStatus(TripInvitation invitation, LocalDateTime now){
        if (invitation.getStatus() == InvitationStatus.PENDING && !invitation.getExpiresAt().isAfter(now)) {
            return InvitationStatus.EXPIRED;
        }
        return invitation.getStatus();
    }

    private void requireTrip(TripInvitation invitation, Long expectedTripId){
        if (expectedTripId != null && !invitation.getTrip().getId().equals(expectedTripId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invitation does not belong to this trip");
        }
    }

    private void requireOwner(Trip trip, User user, String message){
        if (trip.getOwner()==null||!trip.getOwner().getId().equals(user.getId())){
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, message);
        }
    }

    private Trip getTrip(Long tripId){
        return tripRepository.findById(tripId)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Trip not found"));
    }

    private User getUser(String email){
        return userRepository.findByEmail(email)
                .orElseThrow(()->
                        new ResponseStatusException(HttpStatus.NOT_FOUND,"User not found"));
    }

    private TripInvitation getInvitationForInvitee(Long invitationId, User user){
        return tripInvitationRepository.findByIdAndInviteeEmailIgnoreCase(invitationId, user.getEmail())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found"));
    }

    private TripInvitation getInvitationByToken(String token){
        if (token==null||token.isBlank()){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invitation token is required");
        }
        String tokenHash = hashToken(token);
        return tripInvitationRepository.findByTokenHash(tokenHash).orElseThrow(()->
                new ResponseStatusException(HttpStatus.NOT_FOUND,"Invalid invitation token"));
    }

    private void validateInvitation(TripInvitation invitation,User user){
        if (!invitation.getInviteeEmail().equalsIgnoreCase(user.getEmail())){
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"This invitation belongs to another email address");
        }
        if (invitation.getStatus()!=InvitationStatus.PENDING){
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Invitation has already been processed");
        }
        if (!invitation.getExpiresAt().isAfter(LocalDateTime.now())){
            throw new ResponseStatusException(HttpStatus.GONE,"Invitation has expired");
        }
    }

    private String generateToken(){
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hashToken(String token){
        try{
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash= digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        }catch (NoSuchAlgorithmException exception){
            throw new IllegalStateException("SHA-256 algorithm is unavailable",exception);
        }
    }

    private InvitationResponse toResponse(TripInvitation invitation, Boolean emailSent){
        return toResponse(invitation, emailSent, invitation.getStatus());
    }

    private InvitationResponse toResponse(TripInvitation invitation, Boolean emailSent, InvitationStatus status){
        return new InvitationResponse(
                invitation.getId(),
                invitation.getTrip().getId(),
                invitation.getTrip().getTitle(),
                invitation.getInviteeEmail(),
                invitation.getInvitedBy().getId(),
                invitation.getInvitedBy().getFullName(),
                invitation.getProposedRole(),
                status,
                invitation.getExpiresAt(),
                invitation.getCreatedAt(),
                emailSent
        );
    }
}
