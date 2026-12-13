package com.tripsync.planner.client;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Body of POST /plan on the Trip Planner Agent service. */
public record AgentPlanRequest(
        String destination,
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal budget,
        String currency,
        int travellers,
        String origin,
        String preferences
) {
}
