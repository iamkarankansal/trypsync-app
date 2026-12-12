package com.tripsync.support;

import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Full-stack tests: real security filter chain, controllers, services and Flyway schema on H2. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class ApiTestSupport {

    @Autowired
    protected MockMvc mvc;

    protected record TestUser(Long id, String email, String token, String name) {
    }

    protected TestUser newUser(String name) throws Exception {
        String email = name.toLowerCase().replace(' ', '.') + "." + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String registered = mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"%s","email":"%s","password":"password123"}
                                """.formatted(name, email)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long id = ((Number) JsonPath.read(registered, "$.id")).longValue();
        String login = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new TestUser(id, email, JsonPath.read(login, "$.accessToken"), name);
    }

    protected Long createTrip(TestUser owner, String title) throws Exception {
        String body = perform(owner, post("/api/trips"), """
                {"title":"%s","destination":"Goa","startDate":"2027-01-10","endDate":"2027-01-15","budget":50000}
                """.formatted(title))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    /** Owner invites the user, the user accepts in-app through GET /api/invitations/me. */
    protected void addMember(Long tripId, TestUser owner, TestUser member, String role) throws Exception {
        perform(owner, post("/api/trips/{tripId}/invitations", tripId), """
                {"email":"%s","role":"%s"}
                """.formatted(member.email(), role))
                .andExpect(status().isCreated());
        String pending = perform(member, get("/api/invitations/me"), null)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        java.util.List<Number> ids = JsonPath.read(pending, "$[?(@.tripId == " + tripId + ")].invitationId");
        perform(member, post("/api/invitations/{id}/accept", ids.getFirst().longValue()), null)
                .andExpect(status().isOk());
    }

    protected ResultActions perform(TestUser user, MockHttpServletRequestBuilder request, String json) throws Exception {
        if (user != null) {
            request.header("Authorization", "Bearer " + user.token());
        }
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }

    protected String body(ResultActions actions) throws Exception {
        return actions.andReturn().getResponse().getContentAsString();
    }
}
