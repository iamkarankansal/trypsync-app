package com.tripsync.planner.client;

import com.sun.net.httpserver.HttpServer;
import com.tripsync.planner.dto.AiPlanResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Checks the wire format against what the Python agent's /plan endpoint returns. */
class HttpPlannerClientTest {

    private HttpServer server;

    // Trimmed copy of a real /plan response from the agent (FastAPI + pydantic).
    private static final String AGENT_JSON = """
            {"summary":"Two days in Jaipur","currency":"INR","totalEstimatedCost":9000.0,
             "days":[{"date":"2027-01-10","note":"Old city","activities":[
               {"title":"Amber Fort","description":"Morning visit","location":"Amer","startTime":"09:30",
                "endTime":"12:00","estimatedCost":1000.0,"category":"ACTIVITIES"}]}],
             "budgetBreakdown":[{"category":"ACCOMMODATION","amount":6000.0,"note":"2 nights"}],
             "tips":["Carry water"],"withinBudget":true,"details":"## Day 1","model":"openai:gpt-5.4-mini"}
            """;

    private String start(int status, String body, AtomicReference<String> keySeen, AtomicReference<String> bodySeen) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/plan", exchange -> {
            keySeen.set(exchange.getRequestHeaders().getFirst("X-Agent-Key"));
            bodySeen.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    private static AgentPlanRequest request() {
        return new AgentPlanRequest("Jaipur", LocalDate.parse("2027-01-10"), LocalDate.parse("2027-01-11"),
                BigDecimal.valueOf(10000), "INR", 2, null, "forts");
    }

    @Test
    void sendsKeyAndParsesAgentResponse() throws Exception {
        AtomicReference<String> key = new AtomicReference<>();
        AtomicReference<String> sent = new AtomicReference<>();
        HttpPlannerClient client = new HttpPlannerClient(start(200, AGENT_JSON, key, sent), "s3cret", 5);

        AiPlanResponse plan = client.plan(request());

        assertThat(key.get()).isEqualTo("s3cret");
        assertThat(sent.get()).contains("\"destination\":\"Jaipur\"", "\"startDate\":\"2027-01-10\"", "\"travellers\":2");
        assertThat(plan.days()).hasSize(1);
        assertThat(plan.days().getFirst().activities().getFirst().startTime()).isEqualTo(LocalTime.of(9, 30));
        assertThat(plan.totalEstimatedCost()).isEqualByComparingTo("9000");
        assertThat(plan.budgetBreakdown().getFirst().category().name()).isEqualTo("ACCOMMODATION");
    }

    @Test
    void mapsAgentErrors() throws Exception {
        HttpPlannerClient client = new HttpPlannerClient(
                start(502, "{\"error\":\"Planning failed\"}", new AtomicReference<>(), new AtomicReference<>()), "", 5);
        assertThatThrownBy(() -> client.plan(request()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(502));
    }

    @Test
    void notConfiguredIs503() {
        HttpPlannerClient client = new HttpPlannerClient("", "", 5);
        assertThat(client.isConfigured()).isFalse();
        assertThatThrownBy(() -> client.plan(request()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
    }

    @Test
    void unreachableAgentIs503() {
        HttpPlannerClient client = new HttpPlannerClient("http://127.0.0.1:1", "", 5);
        assertThatThrownBy(() -> client.plan(request()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
    }

    @Test
    void slowAgentIs504() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/plan", exchange -> {
            try { Thread.sleep(3000); } catch (InterruptedException ignored) { }
            exchange.close();
        });
        server.start();
        HttpPlannerClient client = new HttpPlannerClient("http://127.0.0.1:" + server.getAddress().getPort(), "", 1);
        assertThatThrownBy(() -> client.plan(request()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(504));
    }
}
