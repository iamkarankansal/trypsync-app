package com.tripsync.planner.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * The days to save, usually the preview as returned (the user may have removed some).
 * existingDays: SKIP keeps days that already have a plan, REPLACE overwrites them.
 * budget: when set, the trip budget is updated too (owner only).
 */
public record ApplyAiPlanRequest(
        @NotEmpty(message = "Choose at least one day to apply") @Size(max = 31)
        List<@Valid AiPlanDay> days,

        ExistingDayMode existingDays,

        @Positive(message = "Budget must be positive")
        BigDecimal budget
) {
    public enum ExistingDayMode { SKIP, REPLACE }
}
