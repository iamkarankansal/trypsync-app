package com.tripsync.invitation.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Sends invitation emails through the Resend HTTP API.
 * When RESEND_API_KEY is empty the app still starts; emails are skipped and the accept link is logged
 * so invitations can be tested locally.
 */
@Service
public class InvitationEmailService {
    private static final Logger log = LoggerFactory.getLogger(InvitationEmailService.class);

    private final RestClient restClient=RestClient.create();

    @Value("${app.email.resend-api-key:}")
    private String resendApiKey;

    @Value("${app.email.from:onboarding@resend.dev}")
    private String fromEmail;

    @Value("${app.invitation.base-url}")
    private String baseUrl;

    @Value("${app.invitation.expiration-hours:48}")
    private int expirationHours;

    public boolean isConfigured(){
        return resendApiKey != null && !resendApiKey.isBlank();
    }

    /** @return true if the email was handed to Resend, false if it was skipped or failed. */
    public boolean sendInvitation(String inviteeEmail,String tripTitle,String rawToken){
        String invitationUrl = baseUrl + "/invitations/accept?token=" + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        if (!isConfigured()) {
            log.warn("RESEND_API_KEY is not set; invitation email to {} was not sent. Accept link: {}", inviteeEmail, invitationUrl);
            return false;
        }
        String emailBody =
                "You have been invited to join the trip: "
                        + tripTitle + "\n\n"
                        + "Open the following link to review and accept "
                        + "the invitation:\n"
                        + invitationUrl + "\n\n"
                        + "This invitation expires after " + expirationHours + " hours.\n\n"
                        + "If you were not expecting this invitation, "
                        + "you can ignore this email.";

        Map<String,Object> requestBody = Map.of(
                "from",fromEmail,
                "to", List.of(inviteeEmail),
                "subject","TripSync - Trip Invitation",
                "text",emailBody
        );
        try {
            restClient.post()
                    .uri("https://api.resend.com/emails")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization","Bearer "+resendApiKey)
                    .body(requestBody)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (RuntimeException exception) {
            log.error("Failed to send invitation email to {}: {}", inviteeEmail, exception.getMessage());
            return false;
        }
    }
}
