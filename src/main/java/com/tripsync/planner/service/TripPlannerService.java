package com.tripsync.planner.service;

import com.tripsync.itinerary.dto.ItineraryResponse;
import com.tripsync.itinerary.entity.Activity;
import com.tripsync.itinerary.entity.Itinerary;
import com.tripsync.itinerary.repository.ActivityRepository;
import com.tripsync.itinerary.repository.ItineraryRepository;
import com.tripsync.itinerary.service.ItineraryService;
import com.tripsync.notification.entity.NotificationType;
import com.tripsync.notification.service.TripNotificationService;
import com.tripsync.planner.client.AgentPlanRequest;
import com.tripsync.planner.client.PlannerClient;
import com.tripsync.planner.dto.*;
import com.tripsync.trip.entity.Trip;
import com.tripsync.trip.repository.TripRepository;
import com.tripsync.trip.service.TripAccessService;
import com.tripsync.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * "Plan with AI": asks the Trip Planner Agent for a day-by-day plan (preview),
 * then saves the chosen days as itinerary days and activities (apply).
 */
@Service
@RequiredArgsConstructor
public class TripPlannerService {
    static final int MAX_TRIP_DAYS = 30;

    private final PlannerClient plannerClient;
    private final PlannerRateLimiter rateLimiter;
    private final TripAccessService access;
    private final TripRepository tripRepository;
    private final ItineraryRepository itineraryRepository;
    private final ActivityRepository activityRepository;
    private final ItineraryService itineraryService;
    private final TripNotificationService notificationService;

    /** Not transactional on purpose: the agent call can take a minute or two. */
    public AiPlanResponse preview(Long tripId, String email, AiPlanRequest request) {
        User user = access.currentUser(email);
        Trip trip = access.getTrip(tripId);
        access.requireEditor(trip, user);
        if (!plannerClient.isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The AI planner is not configured");
        }
        long days = ChronoUnit.DAYS.between(trip.getStartDate(), trip.getEndDate()) + 1;
        if (days > MAX_TRIP_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "AI planning supports trips of up to " + MAX_TRIP_DAYS + " days");
        }
        rateLimiter.acquire(user.getId());

        AgentPlanRequest agentRequest = new AgentPlanRequest(
                trip.getDestination(),
                trip.getStartDate(),
                trip.getEndDate(),
                request.budget() != null ? request.budget() : trip.getBudget(),
                request.currency() != null ? request.currency().toUpperCase(Locale.ROOT) : "INR",
                request.travellers() != null ? request.travellers() : 1,
                blankToNull(request.origin()),
                blankToNull(request.preferences()));
        AiPlanResponse plan = plannerClient.plan(agentRequest);
        return keepTripDays(trip, plan);
    }

    @Transactional
    public ApplyAiPlanResponse apply(Long tripId, String email, ApplyAiPlanRequest request) {
        User user = access.currentUser(email);
        Trip trip = access.getTrip(tripId);
        access.requireEditor(trip, user);

        boolean replace = request.existingDays() == ApplyAiPlanRequest.ExistingDayMode.REPLACE;
        boolean updateBudget = request.budget() != null;
        if (updateBudget && !access.isOwner(trip, user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the trip owner can change the budget");
        }

        Set<LocalDate> seen = new HashSet<>();
        for (AiPlanDay day : request.days()) {
            if (day.date().isBefore(trip.getStartDate()) || day.date().isAfter(trip.getEndDate())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Day " + day.date() + " is outside the trip dates");
            }
            if (!seen.add(day.date())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Day " + day.date() + " appears twice");
            }
            for (AiPlanActivity activity : day.activities()) {
                if (!activity.endTime().isAfter(activity.startTime())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "\"" + activity.title() + "\" on " + day.date() + " must end after it starts");
                }
            }
        }

        int created = 0, replaced = 0, activities = 0;
        List<LocalDate> skipped = new ArrayList<>();
        List<AiPlanDay> ordered = request.days().stream()
                .sorted(Comparator.comparing(AiPlanDay::date)).toList();
        for (AiPlanDay day : ordered) {
            Optional<Itinerary> existing = itineraryRepository.findByTrip_IdAndItineraryDate(tripId, day.date());
            Itinerary itinerary;
            if (existing.isPresent()) {
                if (!replace) {
                    skipped.add(day.date());
                    continue;
                }
                itinerary = existing.get();
                activityRepository.deleteByItineraryId(itinerary.getId());
                replaced++;
            } else {
                itinerary = new Itinerary();
                itinerary.setTrip(trip);
                itinerary.setItineraryDate(day.date());
                created++;
            }
            itinerary.setNotes(blankToNull(day.note()));
            itinerary = itineraryRepository.save(itinerary);

            List<AiPlanActivity> dayActivities = day.activities().stream()
                    .sorted(Comparator.comparing(AiPlanActivity::startTime)).toList();
            for (int i = 0; i < dayActivities.size(); i++) {
                AiPlanActivity a = dayActivities.get(i);
                Activity activity = new Activity();
                activity.setItinerary(itinerary);
                activity.setTitle(a.title().trim());
                activity.setDescription(blankToNull(a.description()));
                activity.setLocation(blankToNull(a.location()));
                activity.setStartTime(a.startTime());
                activity.setEndTime(a.endTime());
                activity.setEstimatedCost(a.estimatedCost());
                activity.setDisplayOrder(i);
                activityRepository.save(activity);
                activities++;
            }
        }

        if (updateBudget) {
            trip.setBudget(request.budget());
            tripRepository.save(trip);
        }

        if (created + replaced > 0) {
            notificationService.notifyTripMembers(trip, user, NotificationType.ITINERARY_UPDATED,
                    "Itinerary updated: " + trip.getTitle(),
                    user.getFullName() + " added an AI-planned itinerary for " + (created + replaced)
                            + " day(s) in " + trip.getTitle() + ".");
        }

        List<ItineraryResponse> itineraries = itineraryService.getItineraries(tripId, email);
        return new ApplyAiPlanResponse(created, replaced, skipped, activities, updateBudget, itineraries);
    }

    /** The agent already filters dates, but never trust it with days outside the trip. */
    private AiPlanResponse keepTripDays(Trip trip, AiPlanResponse plan) {
        List<AiPlanDay> days = plan.days().stream()
                .filter(d -> d.date() != null
                        && !d.date().isBefore(trip.getStartDate())
                        && !d.date().isAfter(trip.getEndDate()))
                .map(d -> new AiPlanDay(d.date(), d.note(), d.activities() == null ? List.of()
                        : d.activities().stream()
                        .filter(a -> a.startTime() != null && a.endTime() != null && a.endTime().isAfter(a.startTime()))
                        .toList()))
                .toList();
        return new AiPlanResponse(plan.summary(), plan.currency(), plan.totalEstimatedCost(), plan.withinBudget(),
                days, plan.budgetBreakdown() == null ? List.of() : plan.budgetBreakdown(),
                plan.tips() == null ? List.of() : plan.tips(), plan.details(), plan.model());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
