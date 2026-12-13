package com.tripsync.planner.dto;

import com.tripsync.itinerary.dto.ItineraryResponse;

import java.time.LocalDate;
import java.util.List;

public record ApplyAiPlanResponse(
        int daysCreated,
        int daysReplaced,
        List<LocalDate> skippedDates,
        int activitiesCreated,
        boolean budgetUpdated,
        List<ItineraryResponse> itineraries
) {
}
