package com.tripsync.planner.client;

import com.tripsync.planner.dto.AiPlanResponse;

/** Talks to the Trip Planner Agent (a separate Python/FastAPI service). */
public interface PlannerClient {

    boolean isConfigured();

    AiPlanResponse plan(AgentPlanRequest request);
}
