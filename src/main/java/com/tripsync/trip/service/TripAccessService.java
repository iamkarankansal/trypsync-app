package com.tripsync.trip.service;

import com.tripsync.trip.entity.Trip;
import com.tripsync.trip.entity.TripMember;
import com.tripsync.trip.entity.TripMemberRole;
import com.tripsync.trip.repository.TripMemberRepository;
import com.tripsync.trip.repository.TripRepository;
import com.tripsync.user.entity.User;
import com.tripsync.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Shared lookups and permission checks for trip-scoped endpoints.
 * Roles: OWNER and EDITOR can change trip content; VIEWER can read and take part in expenses.
 */
@Service
@RequiredArgsConstructor
public class TripAccessService {
    private final UserRepository userRepository;
    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;

    public User currentUser(String email){
        if (email == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated user not found"));
    }

    public Trip getTrip(Long tripId){
        return tripRepository.findById(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
    }

    /** Returns the caller's membership, or 403 if they are not part of the trip. */
    public TripMember requireMember(Trip trip, User user){
        return tripMemberRepository.findByTrip_IdAndUser_Id(trip.getId(), user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this trip"));
    }

    public TripMember requireEditor(Trip trip, User user){
        TripMember member = requireMember(trip, user);
        if (!canEdit(trip, member)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have permission to edit this trip");
        }
        return member;
    }

    public boolean isOwner(Trip trip, User user){
        return trip.getOwner() != null && trip.getOwner().getId().equals(user.getId());
    }

    public boolean canEdit(Trip trip, TripMember member){
        return isOwner(trip, member.getUser())
                || member.getRole() == TripMemberRole.OWNER
                || member.getRole() == TripMemberRole.EDITOR;
    }

    public boolean isMember(Long tripId, Long userId){
        return tripMemberRepository.existsByTrip_IdAndUser_Id(tripId, userId);
    }
}
