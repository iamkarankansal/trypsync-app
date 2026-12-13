package com.tripsync.planner.client;

import com.tripsync.planner.dto.AiPlanResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

@Slf4j
@Component
public class HttpPlannerClient implements PlannerClient {

    private final String baseUrl;
    private final RestClient restClient;

    public HttpPlannerClient(@Value("${app.planner.url:}") String baseUrl,
                             @Value("${app.planner.api-key:}") String apiKey,
                             @Value("${app.planner.timeout-seconds:180}") long timeoutSeconds) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        RestClient.Builder builder = RestClient.builder().requestFactory(factory);
        if (!this.baseUrl.isEmpty()) {
            builder.baseUrl(this.baseUrl);
        }
        if (apiKey != null && !apiKey.isBlank()) {
            builder.defaultHeader("X-Agent-Key", apiKey);
        }
        this.restClient = builder.build();
    }

    @Override
    public boolean isConfigured() {
        return !baseUrl.isEmpty();
    }

    @Override
    public AiPlanResponse plan(AgentPlanRequest request) {
        if (!isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The AI planner is not configured");
        }
        try {
            AiPlanResponse response = restClient.post()
                    .uri("/plan")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(AiPlanResponse.class);
            if (response == null || response.days() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The AI planner returned an empty plan");
            }
            return response;
        } catch (RestClientResponseException e) {
            log.warn("Planner agent returned {}: {}", e.getStatusCode(), e.getResponseBodyAsString());
            if (e.getStatusCode().value() == 401) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The AI planner rejected TripSync's key");
            }
            if (e.getStatusCode().is4xxClientError()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The AI planner could not use these trip details");
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The AI planner could not make a plan. Please try again.");
        } catch (ResourceAccessException e) {
            if (e.getCause() instanceof HttpTimeoutException) {
                log.warn("Planner agent timed out: {}", e.getMessage());
                throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "The AI planner did not respond in time. Please try again.");
            }
            log.warn("Planner agent unreachable: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The AI planner is not reachable right now. Please try again later.");
        }
    }
}
