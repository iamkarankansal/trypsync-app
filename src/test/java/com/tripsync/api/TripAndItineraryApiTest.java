package com.tripsync.api;

import com.jayway.jsonpath.JsonPath;
import com.tripsync.support.ApiTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TripAndItineraryApiTest extends ApiTestSupport {

    private TestUser owner;
    private TestUser editor;
    private TestUser viewer;
    private Long tripId;

    @BeforeEach
    void setUp() throws Exception {
        owner = newUser("Trip Owner");
        editor = newUser("Trip Editor");
        viewer = newUser("Trip Viewer");
        tripId = createTrip(owner, "Kerala");
        addMember(tripId, owner, editor, "EDITOR");
        addMember(tripId, owner, viewer, "VIEWER");
    }

    private Long createDay(TestUser who, String date) throws Exception {
        String body = body(perform(who, post("/api/trips/{t}/itineraries", tripId), "{\"date\":\"" + date + "\",\"note\":\"Day plan\"}")
                .andExpect(status().isCreated()));
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    @Test
    void tripResponseCarriesStatusBudgetAndMyRole() throws Exception {
        perform(viewer, get("/api/trips"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + tripId + ")].myRole", contains("VIEWER")))
                .andExpect(jsonPath("$[?(@.id == " + tripId + ")].status", contains("PLANNED")));
        perform(owner, patch("/api/trips/{t}", tripId), """
                {"title":"Kerala","destination":"Kochi","startDate":"2027-01-10","endDate":"2027-01-15","budget":75000,"status":"ACTIVE"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.budget").value(75000))
                .andExpect(jsonPath("$.myRole").value("OWNER"));
        perform(editor, patch("/api/trips/{t}", tripId), """
                {"title":"Hijack","destination":"Kochi","startDate":"2027-01-10","endDate":"2027-01-15"}
                """)
                .andExpect(status().isForbidden());
    }

    @Test
    void viewersReadButOnlyOwnerAndEditorsChangeTheItinerary() throws Exception {
        Long dayId = createDay(editor, "2027-01-11");
        perform(viewer, post("/api/trips/{t}/itineraries", tripId), "{\"date\":\"2027-01-12\"}")
                .andExpect(status().isForbidden());
        perform(viewer, get("/api/trips/{t}/itineraries/{d}", tripId, dayId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2027-01-11"));
        perform(viewer, get("/api/trips/{t}/itineraries", tripId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        // Viewer gets told about the change.
        perform(viewer, get("/api/notifications"), null)
                .andExpect(jsonPath("$[?(@.type == 'ITINERARY_UPDATED')]", not(empty())));
    }

    @Test
    void itineraryValidation() throws Exception {
        perform(owner, post("/api/trips/{t}/itineraries", tripId), "{\"date\":\"2030-01-01\"}")
                .andExpect(status().isBadRequest());
        createDay(owner, "2027-01-12");
        perform(owner, post("/api/trips/{t}/itineraries", tripId), "{\"date\":\"2027-01-12\"}")
                .andExpect(status().isConflict());
    }

    @Test
    void dayWithActivitiesCanBeDeleted() throws Exception {
        Long dayId = createDay(owner, "2027-01-13");
        String longDescription = "x".repeat(500);
        perform(owner, post("/api/trips/{t}/itineraries/{d}/activities", tripId, dayId), """
                {"title":"Houseboat","description":"%s","location":"Alleppey","startTime":"09:00","endTime":"12:00","estimatedCost":3000}
                """.formatted(longDescription))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayOrder").value(0));
        perform(owner, post("/api/trips/{t}/itineraries/{d}/activities", tripId, dayId), """
                {"title":"Backwards","startTime":"12:00","endTime":"09:00"}
                """)
                .andExpect(status().isBadRequest());
        perform(owner, delete("/api/trips/{t}/itineraries/{d}", tripId, dayId), null)
                .andExpect(status().isNoContent());
        perform(owner, get("/api/trips/{t}/itineraries", tripId), null)
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void memberCanLeaveAndOwnerCanRemove() throws Exception {
        perform(viewer, delete("/api/trips/{t}/members/{u}", tripId, viewer.id()), null)
                .andExpect(status().isNoContent());
        perform(viewer, get("/api/trips/{t}", tripId), null).andExpect(status().isForbidden());
        perform(editor, delete("/api/trips/{t}/members/{u}", tripId, owner.id()), null)
                .andExpect(status().isForbidden());
        perform(owner, delete("/api/trips/{t}/members/{u}", tripId, editor.id()), null)
                .andExpect(status().isNoContent());
        perform(editor, get("/api/notifications"), null)
                .andExpect(jsonPath("$[?(@.type == 'MEMBER_REMOVED')]", hasSize(1)));
    }

    @Test
    void tripWithEverythingInItCanBeDeleted() throws Exception {
        Long dayId = createDay(owner, "2027-01-14");
        perform(owner, post("/api/trips/{t}/itineraries/{d}/activities", tripId, dayId),
                "{\"title\":\"Beach\",\"startTime\":\"10:00\",\"endTime\":\"11:00\"}")
                .andExpect(status().isCreated());
        perform(owner, post("/api/trips/{t}/expenses", tripId), """
                {"title":"Dinner","category":"FOOD","amount":90,"expenseDate":"2027-01-14",
                 "splits":[{"userId":%d,"shareAmount":30},{"userId":%d,"shareAmount":30},{"userId":%d,"shareAmount":30}]}
                """.formatted(owner.id(), editor.id(), viewer.id()))
                .andExpect(status().isCreated());
        perform(viewer, post("/api/trips/{t}/settlements", tripId), "{\"payeeId\":" + owner.id() + ",\"amount\":30}")
                .andExpect(status().isCreated());
        TestUser pending = newUser("Pending Guest");
        perform(owner, post("/api/trips/{t}/invitations", tripId), "{\"email\":\"" + pending.email() + "\",\"role\":\"VIEWER\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.emailSent").value(false));
        MockMultipartFile file = new MockMultipartFile("file", "ticket.pdf", "application/pdf", "%PDF-1.4 test".getBytes());
        mvc.perform(multipart("/api/trips/{t}/documents", tripId).file(file)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isCreated());

        perform(editor, delete("/api/trips/{t}", tripId), null).andExpect(status().isForbidden());
        perform(owner, delete("/api/trips/{t}", tripId), null).andExpect(status().isNoContent());
        perform(owner, get("/api/trips/{t}", tripId), null).andExpect(status().isNotFound());
        perform(pending, get("/api/invitations/me"), null).andExpect(jsonPath("$", hasSize(0)));
    }
}
