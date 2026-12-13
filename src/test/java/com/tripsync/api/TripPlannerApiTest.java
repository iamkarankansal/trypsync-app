package com.tripsync.api;

import com.tripsync.planner.client.AgentPlanRequest;
import com.tripsync.planner.client.PlannerClient;
import com.tripsync.planner.dto.*;
import com.tripsync.support.ApiTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TripPlannerApiTest extends ApiTestSupport {

    @MockitoBean
    private PlannerClient plannerClient;

    private TestUser owner;
    private TestUser editor;
    private TestUser viewer;
    private Long tripId;

    @BeforeEach
    void setUp() throws Exception {
        owner = newUser("Planner Owner");
        editor = newUser("Planner Editor");
        viewer = newUser("Planner Viewer");
        tripId = createTrip(owner, "Goa AI");  // Goa, 2027-01-10 to 2027-01-15, budget 50000
        addMember(tripId, owner, editor, "EDITOR");
        addMember(tripId, owner, viewer, "VIEWER");
        when(plannerClient.isConfigured()).thenReturn(true);
    }

    private static AiPlanActivity act(String title, String start, String end, int cost) {
        return new AiPlanActivity(title, "desc", "Panjim", LocalTime.parse(start), LocalTime.parse(end),
                BigDecimal.valueOf(cost), com.tripsync.expense.entity.ExpenseCategory.ACTIVITIES);
    }

    private static AiPlanResponse agentPlan() {
        return new AiPlanResponse("Beach and forts", "INR", BigDecimal.valueOf(42000), true,
                List.of(
                        new AiPlanDay(LocalDate.parse("2027-01-10"), "Arrival", List.of(act("Beach walk", "17:00", "18:30", 0))),
                        new AiPlanDay(LocalDate.parse("2027-01-11"), "Forts", List.of(
                                act("Fort Aguada", "09:00", "11:00", 500), act("Bad", "14:00", "13:00", 1))),
                        new AiPlanDay(LocalDate.parse("2027-02-01"), "Outside the trip", List.of())),
                List.of(new AiBudgetLine(com.tripsync.expense.entity.ExpenseCategory.ACCOMMODATION, BigDecimal.valueOf(30000), "5 nights")),
                List.of("Book early"), "## details", "openai:test");
    }

    @Test
    void previewSendsTripDetailsAndDropsBadDays() throws Exception {
        when(plannerClient.plan(any())).thenReturn(agentPlan());

        perform(editor, post("/api/trips/{t}/ai-plan", tripId), """
                {"travellers":2,"currency":"inr","preferences":"beaches, seafood"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days", hasSize(2)))
                .andExpect(jsonPath("$.days[1].activities", hasSize(1)))
                .andExpect(jsonPath("$.days[1].activities[0].startTime").value("09:00:00"))
                .andExpect(jsonPath("$.budgetBreakdown[0].category").value("ACCOMMODATION"))
                .andExpect(jsonPath("$.withinBudget").value(true));

        ArgumentCaptor<AgentPlanRequest> sent = ArgumentCaptor.forClass(AgentPlanRequest.class);
        verify(plannerClient).plan(sent.capture());
        assertThat(sent.getValue().destination()).isEqualTo("Goa");
        assertThat(sent.getValue().startDate()).isEqualTo(LocalDate.parse("2027-01-10"));
        assertThat(sent.getValue().endDate()).isEqualTo(LocalDate.parse("2027-01-15"));
        assertThat(sent.getValue().budget()).isEqualByComparingTo("50000");  // trip budget by default
        assertThat(sent.getValue().currency()).isEqualTo("INR");
        assertThat(sent.getValue().travellers()).isEqualTo(2);
    }

    @Test
    void viewersCannotPlanAndAgentErrorsAreJson() throws Exception {
        perform(viewer, post("/api/trips/{t}/ai-plan", tripId), "{}")
                .andExpect(status().isForbidden());

        when(plannerClient.plan(any())).thenThrow(
                new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "The AI planner did not respond in time. Please try again."));
        perform(owner, post("/api/trips/{t}/ai-plan", tripId), null)
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.message", containsString("did not respond")));

        when(plannerClient.isConfigured()).thenReturn(false);
        perform(owner, post("/api/trips/{t}/ai-plan", tripId), "{}")
                .andExpect(status().isServiceUnavailable());

        perform(owner, post("/api/trips/{t}/ai-plan", tripId), "{\"currency\":\"rupees\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void applyCreatesDaysSkipsOrReplacesExistingAndSetsBudget() throws Exception {
        // An existing hand-made plan for the 11th.
        String existing = body(perform(owner, post("/api/trips/{t}/itineraries", tripId),
                "{\"date\":\"2027-01-11\",\"note\":\"Mine\"}").andExpect(status().isCreated()));
        Number existingId = com.jayway.jsonpath.JsonPath.read(existing, "$.id");

        String plan = """
                {"days":[
                  {"date":"2027-01-11","note":"Forts","activities":[
                    {"title":"Lunch","startTime":"13:00","endTime":"14:00","estimatedCost":800,"category":"FOOD"},
                    {"title":"Fort Aguada","location":"Candolim","startTime":"09:00","endTime":"11:00","estimatedCost":500}]},
                  {"date":"2027-01-10","note":"Arrival","activities":[
                    {"title":"Beach walk","startTime":"17:00","endTime":"18:30","estimatedCost":0}]}
                ],
                "existingDays":"SKIP"}
                """;
        perform(editor, post("/api/trips/{t}/ai-plan/apply", tripId), plan)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.daysCreated").value(1))
                .andExpect(jsonPath("$.daysReplaced").value(0))
                .andExpect(jsonPath("$.skippedDates[0]").value("2027-01-11"))
                .andExpect(jsonPath("$.activitiesCreated").value(1))
                .andExpect(jsonPath("$.itineraries", hasSize(2)));

        perform(editor, post("/api/trips/{t}/ai-plan/apply", tripId), plan.replace("SKIP", "REPLACE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.daysCreated").value(0))
                .andExpect(jsonPath("$.daysReplaced").value(2));
        perform(viewer, get("/api/trips/{t}/itineraries/{d}", tripId, existingId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notes").value("Forts"))
                .andExpect(jsonPath("$.activities[*].title", contains("Fort Aguada", "Lunch")))
                .andExpect(jsonPath("$.activities[0].displayOrder").value(0));

        // Only the owner may change the budget.
        String withBudget = plan.replace("\"existingDays\":\"SKIP\"", "\"existingDays\":\"SKIP\",\"budget\":42000");
        perform(editor, post("/api/trips/{t}/ai-plan/apply", tripId), withBudget)
                .andExpect(status().isForbidden());
        perform(owner, post("/api/trips/{t}/ai-plan/apply", tripId), withBudget)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.budgetUpdated").value(true));
        perform(owner, get("/api/trips/{t}", tripId), null)
                .andExpect(jsonPath("$.budget").value(42000));

        perform(viewer, get("/api/notifications"), null)
                .andExpect(jsonPath("$[?(@.message =~ /.*AI-planned.*/)]", not(empty())));
    }

    @Test
    void applyValidatesDays() throws Exception {
        perform(viewer, post("/api/trips/{t}/ai-plan/apply", tripId),
                "{\"days\":[{\"date\":\"2027-01-10\",\"activities\":[]}]}")
                .andExpect(status().isForbidden());
        perform(owner, post("/api/trips/{t}/ai-plan/apply", tripId),
                "{\"days\":[{\"date\":\"2030-01-10\",\"activities\":[]}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("outside the trip dates")));
        perform(owner, post("/api/trips/{t}/ai-plan/apply", tripId),
                "{\"days\":[{\"date\":\"2027-01-10\",\"activities\":[{\"title\":\"x\",\"startTime\":\"10:00\",\"endTime\":\"09:00\"}]}]}")
                .andExpect(status().isBadRequest());
        perform(owner, post("/api/trips/{t}/ai-plan/apply", tripId), "{\"days\":[]}")
                .andExpect(status().isBadRequest());
    }
}
