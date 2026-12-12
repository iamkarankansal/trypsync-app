package com.tripsync.notification.dto;

import com.tripsync.notification.entity.NotificationType;

import java.time.LocalDateTime;

public record NotificationResponse(
        Long id,
        Long tripId,
        String tripTitle,
        NotificationType type,
        String title,
        String  message,
        boolean read,
        LocalDateTime createdAt
) {
}
