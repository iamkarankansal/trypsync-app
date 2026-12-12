package com.tripsync.itinerary.repository;

import com.tripsync.itinerary.entity.Activity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ActivityRepository extends JpaRepository<Activity,Long> {

    List<Activity> findByItineraryIdOrderByDisplayOrderAsc(Long itineraryId);
    Optional<Activity> findByIdAndItineraryId(Long id, Long itineraryId);

    @Modifying(flushAutomatically = true)
    @Query("delete from Activity a where a.itinerary.id = :itineraryId")
    void deleteByItineraryId(@Param("itineraryId") Long itineraryId);

    @Modifying
    @Query("delete from Activity a where a.itinerary.id in (select i.id from Itinerary i where i.trip.id = :tripId)")
    void deleteByTripId(@Param("tripId") Long tripId);
}
