package com.tripsync.planner.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record AiPlanDay(
        @NotNull(message = "Day date is required")
        LocalDate date,

        @Size(max = 1000)
        String note,

        @NotNull @Size(max = 20, message = "At most 20 activities per day")
        List<@Valid AiPlanActivity> activities
) {
}
