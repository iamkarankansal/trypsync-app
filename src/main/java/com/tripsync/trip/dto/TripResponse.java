package com.tripsync.trip.dto;

import com.tripsync.trip.entity.TripMemberRole;
import com.tripsync.trip.entity.TripStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

/** myRole is the authenticated user's role in this trip (OWNER, EDITOR or VIEWER). */
public record TripResponse(

        Long id,
        String title,
        String description,
        String destination,
        LocalDate startDate,
        LocalDate endDate,
        Long ownerId,
        String ownerName,
        TripStatus status,
        BigDecimal budget,
        TripMemberRole myRole
) {
}
