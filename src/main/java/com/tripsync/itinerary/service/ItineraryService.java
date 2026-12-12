package com.tripsync.itinerary.service;

import com.tripsync.itinerary.dto.*;
import com.tripsync.itinerary.entity.Activity;
import com.tripsync.itinerary.entity.Itinerary;
import com.tripsync.itinerary.repository.ActivityRepository;
import com.tripsync.itinerary.repository.ItineraryRepository;
import com.tripsync.notification.entity.NotificationType;
import com.tripsync.notification.service.TripNotificationService;
import com.tripsync.trip.entity.Trip;
import com.tripsync.trip.service.TripAccessService;
import com.tripsync.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Itinerary days and their activities.
 * Any member can read; the owner and EDITORs can create, change and delete.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ItineraryService {
    private final ActivityRepository activityRepository;
    private final ItineraryRepository itineraryRepository;
    private final TripAccessService access;
    private final TripNotificationService notificationService;

    public ItineraryResponse createItinerary(Long tripId, String authenticatedEmail,
                                             CreateItineraryRequest request){
        User user = access.currentUser(authenticatedEmail);
        Trip trip = access.getTrip(tripId);
        access.requireEditor(trip,user);
        LocalDate date = request.date();
        validateDateInTrip(trip, date);
        if (itineraryRepository.existsByTrip_IdAndItineraryDate(tripId,date)){
            throw new ResponseStatusException(HttpStatus.CONFLICT,"An itinerary already exists for this date");
        }
        Itinerary  itinerary = new Itinerary();
        itinerary.setTrip(trip);
        itinerary.setItineraryDate(date);
        itinerary.setNotes(request.note());
        Itinerary saved = itineraryRepository.save(itinerary);
        notifyChange(trip, user, user.getFullName() + " added a plan for " + date + " in " + trip.getTitle() + ".");
        return toItineraryResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<ItineraryResponse> getItineraries(Long tripId,String authenticatedEmail){
        User user = access.currentUser(authenticatedEmail);
        Trip trip = access.getTrip(tripId);
        access.requireMember(trip,user);
        return itineraryRepository.findByTrip_IdOrderByItineraryDateAsc(tripId)
                .stream()
                .map(this::toItineraryResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ItineraryResponse getItinerary(Long tripId,Long itineraryId,String authenticatedEmail){
        User user = access.currentUser(authenticatedEmail);
        Trip trip = access.getTrip(tripId);
        access.requireMember(trip,user);
        return toItineraryResponse(getItineraryForTrip(tripId,itineraryId));
    }

    public ItineraryResponse updateItinerary(Long tripId, Long itineraryId, String authenticatedEmail, UpdateItineraryRequest request){
        User user = access.currentUser(authenticatedEmail);
        Trip trip = access.getTrip(tripId);
        access.requireEditor(trip,user);
        Itinerary itinerary = getItineraryForTrip(tripId,itineraryId);
        validateDateInTrip(trip, request.date());
        if (itineraryRepository.existsByTrip_IdAndItineraryDateAndIdNot(tripId,request.date(),itineraryId)){
            throw new ResponseStatusException(HttpStatus.CONFLICT,"An itinerary already exists for this date");
        }
        itinerary.setItineraryDate(request.date());
        itinerary.setNotes(request.note());
        Itinerary saved = itineraryRepository.save(itinerary);
        notifyChange(trip, user, user.getFullName() + " updated the plan for " + request.date() + " in " + trip.getTitle() + ".");
        return toItineraryResponse(saved);
    }

    public void deleteItinerary(Long tripId, Long itineraryId, String authenticatedEmail){
        User user = access.currentUser(authenticatedEmail);
        Trip trip = access.getTrip(tripId);
        access.requireEditor(trip,user);
        Itinerary itinerary = getItineraryForTrip(tripId,itineraryId);
        LocalDate date = itinerary.getItineraryDate();
        activityRepository.deleteByItineraryId(itineraryId);
        itineraryRepository.delete(itinerary);
        notifyChange(trip, user, user.getFullName() + " removed the plan for " + date + " in " + trip.getTitle() + ".");
    }

    public ActivityResponse createActivity(Long tripId, Long itineraryId, String authenticatedEmail, CreateActivityRequest request){
        User user = access.currentUser(authenticatedEmail);
        Trip trip = access.getTrip(tripId);
        access.requireEditor(trip,user);
        Itinerary itinerary = getItineraryForTrip(tripId,itineraryId);
        validateActivityTimes(request.startTime(),request.endTime());
        Activity activity = new Activity();
        activity.setItinerary(itinerary);
        activity.setTitle(request.title().trim());
        activity.setDescription(request.description());
        activity.setLocation(request.location());
        activity.setStartTime(request.startTime());
        activity.setEndTime(request.endTime());
        activity.setEstimatedCost(request.estimatedCost());
        activity.setDisplayOrder(request.displayOrder() == null ? 0 : request.displayOrder());
        Activity saved = activityRepository.save(activity);
        notifyChange(trip, user, user.getFullName() + " added \"" + saved.getTitle() + "\" on "
                + itinerary.getItineraryDate() + " in " + trip.getTitle() + ".");
        return toActivityResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<ActivityResponse> getActivities(Long tripId, Long itineraryId, String authenticatedEmail) {
        User user = access.currentUser(authenticatedEmail);
        Trip trip = access.getTrip(tripId);
        access.requireMember(trip,user);
        Itinerary itinerary = getItineraryForTrip(tripId,itineraryId);
        return activityRepository.findByItineraryIdOrderByDisplayOrderAsc(itinerary.getId())
                .stream()
                .map(this::toActivityResponse)
                .toList();
    }

    public ActivityResponse updateActivity(Long tripId,Long itineraryId,
                                           Long activityId,String authenticatedEmail,
                                           UpdateActivityRequest request){
        User user = access.currentUser(authenticatedEmail);
        Trip trip = access.getTrip(tripId);
        access.requireEditor(trip,user);
        Itinerary itinerary = getItineraryForTrip(tripId,itineraryId);
        Activity activity = activityRepository.findByIdAndItineraryId(activityId,itineraryId)
                .orElseThrow(()->
                new ResponseStatusException(HttpStatus.NOT_FOUND,"Activity not found"));
        validateActivityTimes(request.startTime(),request.endTime());
        activity.setTitle(request.title().trim());
        activity.setDescription(request.description());
        activity.setLocation(request.location());
        activity.setStartTime(request.startTime());
        activity.setEndTime(request.endTime());
        activity.setEstimatedCost(request.estimatedCost());
        activity.setDisplayOrder(request.displayOrder() == null ? activity.getDisplayOrder() : request.displayOrder());
        Activity saved = activityRepository.save(activity);
        notifyChange(trip, user, user.getFullName() + " updated \"" + saved.getTitle() + "\" on "
                + itinerary.getItineraryDate() + " in " + trip.getTitle() + ".");
        return toActivityResponse(saved);
    }

    public void deleteActivity(Long tripId,Long itineraryId,
                               Long activityId,String authenticatedEmail){
        User user = access.currentUser(authenticatedEmail);
        Trip trip = access.getTrip(tripId);
        access.requireEditor(trip,user);
        Itinerary itinerary = getItineraryForTrip(tripId,itineraryId);
        Activity activity = activityRepository.findByIdAndItineraryId(activityId,itineraryId)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Activity not found"));
        String title = activity.getTitle();
        activityRepository.delete(activity);
        notifyChange(trip, user, user.getFullName() + " removed \"" + title + "\" from "
                + itinerary.getItineraryDate() + " in " + trip.getTitle() + ".");
    }

    private void notifyChange(Trip trip, User actor, String message){
        notificationService.notifyTripMembers(trip, actor, NotificationType.ITINERARY_UPDATED,
                "Itinerary updated: " + trip.getTitle(), message);
    }

    private Itinerary getItineraryForTrip(Long tripId,Long itineraryId){
        Itinerary itinerary = itineraryRepository.findById(itineraryId)
                .orElseThrow(()->
                        new ResponseStatusException(HttpStatus.NOT_FOUND,"Itinerary not found"));
        if (!itinerary.getTrip().getId().equals(tripId)){
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Itinerary not found for this trip");
        }
        return itinerary;
    }

    private void validateDateInTrip(Trip trip, LocalDate date){
        if (date.isBefore(trip.getStartDate()) || date.isAfter(trip.getEndDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Itinerary date must be between the trip start and end dates");
        }
    }

    private void validateActivityTimes(LocalTime startTime, LocalTime endTime){
        if (!endTime.isAfter(startTime)){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Activity end time must be after start time");
        }
    }

    private ItineraryResponse toItineraryResponse(Itinerary itinerary){
        List<ActivityResponse> activities = activityRepository.findByItineraryIdOrderByDisplayOrderAsc(itinerary.getId())
                .stream()
                .map(this::toActivityResponse)
                .toList();
        return new ItineraryResponse(itinerary.getId(), itinerary.getTrip().getId(),itinerary.getItineraryDate(),itinerary.getNotes(),activities);
    }

    private ActivityResponse toActivityResponse(Activity activity){
        return new ActivityResponse(
                activity.getId(),
                activity.getTitle(),
                activity.getDescription(),
                activity.getLocation(),
                activity.getStartTime(),
                activity.getEndTime(),
                activity.getEstimatedCost(),
                activity.getDisplayOrder()
                );
    }
}
