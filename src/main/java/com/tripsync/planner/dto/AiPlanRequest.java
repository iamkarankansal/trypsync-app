package com.tripsync.planner.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/**
 * What the user adds on top of the trip itself (destination and dates come from the trip).
 * budget defaults to the trip budget when left out.
 */
public record AiPlanRequest(
        @Positive(message = "Budget must be positive")
        BigDecimal budget,

        @Pattern(regexp = "^[A-Za-z]{3}$", message = "Currency must be a 3-letter code like INR")
        String currency,

        @Min(value = 1, message = "At least one traveller") @Max(value = 50, message = "At most 50 travellers")
        Integer travellers,

        @Size(max = 200)
        String origin,

        @Size(max = 1000)
        String preferences
) {
}
