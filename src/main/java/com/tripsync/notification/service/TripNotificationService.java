package com.tripsync.notification.service;

import com.tripsync.notification.dto.NotificationResponse;
import com.tripsync.notification.dto.UnreadCountResponse;
import com.tripsync.notification.entity.NotificationType;
import com.tripsync.notification.entity.TripNotification;
import com.tripsync.notification.repository.TripNotificationRepository;
import com.tripsync.trip.entity.Trip;
import com.tripsync.trip.entity.TripMember;
import com.tripsync.trip.repository.TripMemberRepository;
import com.tripsync.user.entity.User;
import com.tripsync.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class TripNotificationService {
    private static final int MAX_TITLE = 150;
    private static final int MAX_MESSAGE = 1000;

    private final TripNotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final TripMemberRepository tripMemberRepository;

    @Transactional
    public void createNotification(User recipient, Trip trip, NotificationType type,
                                   String  title, String message){
        TripNotification notification = new TripNotification();
        notification.setRecipient(recipient);
        notification.setTrip(trip);
        notification.setType(type);
        notification.setTitle(truncate(title, MAX_TITLE));
        notification.setMessage(truncate(message, MAX_MESSAGE));
        notification.setRead(false);
        notificationRepository.save(notification);
    }

    /** Notifies every current member of the trip except the person who made the change. */
    @Transactional
    public void notifyTripMembers(Trip trip, User actor, NotificationType type, String title, String message){
        List<User> recipients = tripMemberRepository.findByTrip_Id(trip.getId()).stream()
                .map(TripMember::getUser)
                .toList();
        notifyUsers(recipients, trip, actor, type, title, message);
    }

    /** Notifies each distinct user once, skipping the actor. */
    @Transactional
    public void notifyUsers(Collection<User> recipients, Trip trip, User actor, NotificationType type,
                            String title, String message){
        Map<Long, User> unique = new LinkedHashMap<>();
        for (User user : recipients) {
            if (user != null && (actor == null || !Objects.equals(user.getId(), actor.getId()))) {
                unique.putIfAbsent(user.getId(), user);
            }
        }
        unique.values().forEach(user -> createNotification(user, trip, type, title, message));
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> getMyNotifications(String email){
        User user = getUser(email);
        return notificationRepository.findAllByRecipient_IdOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount(String email){
        User user = getUser(email);
        return new UnreadCountResponse(notificationRepository.countByRecipient_IdAndReadFalse(user.getId()));
    }

    @Transactional
    public NotificationResponse markAsRead(Long notificationId,String  email){
        User user = getUser(email);
        TripNotification notification = notificationRepository.findByIdAndRecipient_Id(notificationId,user.getId())
                .orElseThrow(()->
                        new ResponseStatusException(HttpStatus.NOT_FOUND,"Notification not found"));
        notification.setRead(true);
        return toResponse(notificationRepository.save(notification));
    }

    @Transactional
    public UnreadCountResponse markAllAsRead(String email){
        User user = getUser(email);
        notificationRepository.markAllRead(user.getId());
        return new UnreadCountResponse(0);
    }

    private  User getUser(String email){
        return userRepository.findByEmail(email)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"User not found"));
    }

    private static String truncate(String value, int max){
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    private NotificationResponse toResponse(TripNotification notification){
        return new NotificationResponse(
                notification.getId(),
                notification.getTrip().getId(),
                notification.getTrip().getTitle(),
                notification.getType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt()
        );
    }
}
