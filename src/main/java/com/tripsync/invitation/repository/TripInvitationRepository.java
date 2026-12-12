package com.tripsync.invitation.repository;

import com.tripsync.invitation.entity.InvitationStatus;
import com.tripsync.invitation.entity.TripInvitation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TripInvitationRepository extends JpaRepository<TripInvitation,Long> {
    List<TripInvitation> findByInviteeEmailIgnoreCase(String inviteeEmail);
    List<TripInvitation> findByInviteeEmailIgnoreCaseAndStatusOrderByCreatedAtDesc(String inviteeEmail, InvitationStatus status);
    List<TripInvitation> findByTripId(Long tripId);
    List<TripInvitation> findByTripIdOrderByCreatedAtDesc(Long tripId);
    Optional<TripInvitation> findByIdAndInviteeEmailIgnoreCase(Long id, String inviteeEmail);
    Optional<TripInvitation> findByIdAndTripId(Long id, Long tripId);
    Optional<TripInvitation>findByTokenHash(String tokenHash);
    boolean existsByTrip_IdAndInviteeEmailIgnoreCaseAndStatus(Long tripId,
                                                              String inviteeEmail, InvitationStatus status);

    @Modifying
    @Query("delete from TripInvitation i where i.trip.id = :tripId")
    void deleteByTripId(@Param("tripId") Long tripId);
}
