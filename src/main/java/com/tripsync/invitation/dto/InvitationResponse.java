package com.tripsync.invitation.dto;

import com.tripsync.invitation.entity.InvitationStatus;
import com.tripsync.trip.entity.TripMemberRole;

import java.time.LocalDateTime;

/**
 * emailSent is only set on the create response: false means the invitation exists but the email
 * could not be sent (for example RESEND_API_KEY is not configured). It is null elsewhere.
 */
public record InvitationResponse(
        Long invitationId,
        Long tripId,
        String tripTitle,
        String inviteeEmail,
        Long invitedById,
        String invitedByName,
        TripMemberRole proposedRole,
        InvitationStatus status,
        LocalDateTime expiresAt,
        LocalDateTime createdAt,
        Boolean emailSent
) {
}
