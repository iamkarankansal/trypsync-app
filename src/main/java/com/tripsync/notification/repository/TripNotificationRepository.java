package com.tripsync.notification.repository;

import com.tripsync.notification.entity.TripNotification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TripNotificationRepository extends JpaRepository<TripNotification,Long> {
    List<TripNotification> findAllByRecipient_IdOrderByCreatedAtDesc(Long recipientId);

    Optional<TripNotification> findByIdAndRecipient_Id(Long notificationId,Long recipientId);

    long countByRecipient_IdAndReadFalse(Long recipientId);

    @Modifying
    @Query("update TripNotification n set n.read = true where n.recipient.id = :recipientId and n.read = false")
    int markAllRead(@Param("recipientId") Long recipientId);

    @Modifying
    @Query("delete from TripNotification n where n.trip.id = :tripId")
    void deleteByTripId(@Param("tripId") Long tripId);

    @Modifying
    @Query("delete from TripNotification n where n.recipient.id = :userId")
    void deleteByRecipientId(@Param("userId") Long userId);
}
