package com.tripsync.api;

import com.jayway.jsonpath.JsonPath;
import com.tripsync.invitation.service.InvitationEmailService;
import com.tripsync.support.ApiTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InvitationApiTest extends ApiTestSupport {

    @MockitoBean
    private InvitationEmailService emailService;

    private TestUser owner;
    private TestUser guest;
    private Long tripId;

    @BeforeEach
    void setUp() throws Exception {
        owner = newUser("Owner");
        guest = newUser("Guest");
        tripId = createTrip(owner, "Ladakh");
        when(emailService.sendInvitation(anyString(), anyString(), anyString())).thenReturn(true);
    }

    /** Invites the guest and returns the raw token that went into the email. */
    private String inviteAndCaptureToken(String role) throws Exception {
        perform(owner, post("/api/trips/{t}/invitations", tripId), "{\"email\":\"" + guest.email() + "\",\"role\":\"" + role + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.tripTitle").value("Ladakh"))
                .andExpect(jsonPath("$.invitedByName").value("Owner"))
                .andExpect(jsonPath("$.emailSent").value(true));
        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendInvitation(eq(guest.email()), eq("Ladakh"), token.capture());
        return token.getValue();
    }

    @Test
    void emailLinkTokenCanBeAcceptedWithoutTripId() throws Exception {
        String token = inviteAndCaptureToken("EDITOR");
        perform(guest, post("/api/invitations/accept").param("token", token), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.tripId").value(tripId));
        perform(guest, get("/api/trips/{t}", tripId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myRole").value("EDITOR"));
        perform(owner, get("/api/notifications"), null)
                .andExpect(jsonPath("$[?(@.type == 'INVITATION_ACCEPTED')]", hasSize(1)));
    }

    @Test
    void wrongTripIdIsRejectedBeforeAnythingChanges() throws Exception {
        String token = inviteAndCaptureToken("VIEWER");
        Long otherTrip = createTrip(owner, "Other trip");
        perform(guest, post("/api/trips/{t}/invitations/accept", otherTrip).param("token", token), null)
                .andExpect(status().isBadRequest());
        // Still pending, and the guest did not join.
        perform(guest, get("/api/trips/{t}", tripId), null).andExpect(status().isForbidden());
        perform(guest, get("/api/invitations/me"), null)
                .andExpect(jsonPath("$[?(@.tripId == " + tripId + ")]", hasSize(1)));
        // The trip-scoped route still works with the right id.
        perform(guest, post("/api/trips/{t}/invitations/accept", tripId).param("token", token), null)
                .andExpect(status().isOk());
    }

    @Test
    void guestCanDeclineByToken() throws Exception {
        String token = inviteAndCaptureToken("VIEWER");
        perform(guest, post("/api/invitations/reject").param("token", token), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        perform(guest, post("/api/invitations/accept").param("token", token), null)
                .andExpect(status().isConflict());
    }

    @Test
    void anotherUserCannotUseTheToken() throws Exception {
        String token = inviteAndCaptureToken("VIEWER");
        TestUser thief = newUser("Thief");
        perform(thief, post("/api/invitations/accept").param("token", token), null)
                .andExpect(status().isForbidden());
        perform(thief, post("/api/invitations/accept").param("token", "made-up"), null)
                .andExpect(status().isNotFound());
    }

    @Test
    void ownerCanListAndCancelInvitations() throws Exception {
        inviteAndCaptureToken("VIEWER");
        String list = body(perform(owner, get("/api/trips/{t}/invitations", tripId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1))));
        long invitationId = ((Number) JsonPath.read(list, "$[0].invitationId")).longValue();

        perform(guest, get("/api/trips/{t}/invitations", tripId), null).andExpect(status().isForbidden());

        perform(owner, delete("/api/trips/{t}/invitations/{i}", tripId, invitationId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        perform(guest, get("/api/invitations/me"), null)
                .andExpect(jsonPath("$", hasSize(0)));
        perform(guest, post("/api/invitations/{i}/accept", invitationId), null)
                .andExpect(status().isConflict());
    }

    @Test
    void duplicatePendingInvitationIs409AndGuestGetsNotified() throws Exception {
        inviteAndCaptureToken("VIEWER");
        perform(owner, post("/api/trips/{t}/invitations", tripId), "{\"email\":\"" + guest.email() + "\",\"role\":\"VIEWER\"}")
                .andExpect(status().isConflict());
        perform(guest, get("/api/notifications"), null)
                .andExpect(jsonPath("$[?(@.type == 'INVITATION_RECEIVED')]", hasSize(1)));
    }
}
