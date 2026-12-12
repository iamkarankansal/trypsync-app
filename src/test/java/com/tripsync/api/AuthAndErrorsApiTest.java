package com.tripsync.api;

import com.tripsync.support.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthAndErrorsApiTest extends ApiTestSupport {

    @Test
    void requestsWithoutTokenGet401Json() throws Exception {
        mvc.perform(get("/api/trips"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.path").value("/api/trips"));
    }

    @Test
    void changePasswordIsNoLongerPublic() throws Exception {
        mvc.perform(patch("/auth/change-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"x\",\"newPassword\":\"password999\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordGets401ApiError() throws Exception {
        TestUser user = newUser("Wrong Pass");
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + user.email() + "\",\"password\":\"not-the-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void loginIgnoresEmailCase() throws Exception {
        TestUser user = newUser("Case User");
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + user.email().toUpperCase() + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"));
    }

    @Test
    void registerValidationErrorsAre400WithFieldDetails() throws Exception {
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\",\"email\":\"not-an-email\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.email").exists())
                .andExpect(jsonPath("$.validationErrors.fullName").exists())
                .andExpect(jsonPath("$.validationErrors.password").exists());
    }

    @Test
    void duplicateEmailIs409() throws Exception {
        TestUser user = newUser("Dup User");
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Other\",\"email\":\"" + user.email() + "\",\"password\":\"password123\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void meReturnsCurrentUserAndCanRename() throws Exception {
        TestUser user = newUser("Me User");
        perform(user, get("/api/users/me"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.id()))
                .andExpect(jsonPath("$.email").value(user.email()))
                .andExpect(jsonPath("$.role").value("USER"));
        perform(user, patch("/api/users/me"), "{\"fullName\":\"Renamed\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Renamed"));
    }

    @Test
    void regularUsersCannotUseAdminEndpoints() throws Exception {
        TestUser user = newUser("Not Admin");
        perform(user, get("/api/admin/users"), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void unknownTripIs404AndBadIdIs400() throws Exception {
        TestUser user = newUser("Lost User");
        perform(user, get("/api/trips/999999"), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
        perform(user, get("/api/trips/not-a-number"), null)
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidTripBodyIs400() throws Exception {
        TestUser user = newUser("Bad Body");
        perform(user, post("/api/trips"), "{\"title\":\"x\",\"destination\":\"y\",\"startDate\":\"2027-02-10\",\"endDate\":\"2027-02-01\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("End date cannot be before start date"));
        perform(user, post("/api/trips"), "{\"title\":\"x\",\"destination\":\"y\",\"startDate\":\"not-a-date\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void corsPreflightAllowsTheFrontendOrigin() throws Exception {
        mvc.perform(options("/api/trips")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }
}
