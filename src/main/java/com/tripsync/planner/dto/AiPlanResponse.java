package com.tripsync.planner.dto;

import java.math.BigDecimal;
import java.util.List;

/** A plan preview from the AI agent. Nothing is saved until it is applied. */
public record AiPlanResponse(
        String summary,
        String currency,
        BigDecimal totalEstimatedCost,
        Boolean withinBudget,
        List<AiPlanDay> days,
        List<AiBudgetLine> budgetBreakdown,
        List<String> tips,
        String details,
        String model
) {
}
