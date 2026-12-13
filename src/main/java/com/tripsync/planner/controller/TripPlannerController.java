package com.tripsync.planner.controller;

import com.tripsync.planner.dto.AiPlanRequest;
import com.tripsync.planner.dto.AiPlanResponse;
import com.tripsync.planner.dto.ApplyAiPlanRequest;
import com.tripsync.planner.dto.ApplyAiPlanResponse;
import com.tripsync.planner.service.TripPlannerService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/trips/{tripId}/ai-plan")
public class TripPlannerController {
    private final TripPlannerService plannerService;

    @Operation(summary = "Ask the AI agent for a day-by-day plan and budget (preview, nothing is saved)")
    @PostMapping
    public AiPlanResponse preview(@PathVariable Long tripId,
                                  @Valid @RequestBody(required = false) AiPlanRequest request,
                                  Authentication authentication) {
        AiPlanRequest body = request != null ? request : new AiPlanRequest(null, null, null, null, null);
        return plannerService.preview(tripId, authentication.getName(), body);
    }

    @Operation(summary = "Save the chosen AI-planned days as itinerary days and activities")
    @PostMapping("/apply")
    public ApplyAiPlanResponse apply(@PathVariable Long tripId,
                                     @Valid @RequestBody ApplyAiPlanRequest request,
                                     Authentication authentication) {
        return plannerService.apply(tripId, authentication.getName(), request);
    }
}
