package com.tripsync.api;

import com.jayway.jsonpath.JsonPath;
import com.tripsync.support.ApiTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ExpenseSettlementApiTest extends ApiTestSupport {

    private TestUser alice;
    private TestUser bob;
    private Long tripId;

    @BeforeEach
    void setUp() throws Exception {
        alice = newUser("Alice");
        bob = newUser("Bob");
        tripId = createTrip(alice, "Goa trip");
        addMember(tripId, alice, bob, "VIEWER");
    }

    private String expenseJson(String title, String amount, long aId, String aShare, long bId, String bShare) {
        return """
                {"title":"%s","category":"FOOD","amount":%s,"expenseDate":"2027-01-11",
                 "splits":[{"userId":%d,"shareAmount":%s},{"userId":%d,"shareAmount":%s}]}
                """.formatted(title, amount, aId, aShare, bId, bShare);
    }

    private Long createExpense(TestUser who, String json) throws Exception {
        String body = body(perform(who, post("/api/trips/{t}/expenses", tripId), json).andExpect(status().isCreated()));
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private String balanceOf(TestUser user) throws Exception {
        String body = body(perform(alice, get("/api/trips/{t}/balances", tripId), null).andExpect(status().isOk()));
        java.util.List<Object> values = JsonPath.read(body, "$[?(@.userId == " + user.id() + ")].netBalance");
        return new java.math.BigDecimal(values.getFirst().toString()).stripTrailingZeros().toPlainString();
    }

    @Test
    void expenseLifecycleKeepsBalancesCorrect() throws Exception {
        Long expenseId = createExpense(alice, expenseJson("Dinner", "100.00", alice.id(), "50.00", bob.id(), "50.00"));
        assertThat(balanceOf(alice)).isEqualTo("50");
        assertThat(balanceOf(bob)).isEqualTo("-50");

        perform(bob, get("/api/trips/{t}/expenses", tripId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].title").value("Dinner"))
                .andExpect(jsonPath("$[0].paidById").value(alice.id()))
                .andExpect(jsonPath("$[0].paidByName").value("Alice"))
                .andExpect(jsonPath("$[0].splits", hasSize(2)));

        // Edit: new amount and splits replace the old ones (balances must follow, not go stale in the cache).
        perform(alice, put("/api/trips/{t}/expenses/{e}", tripId, expenseId),
                expenseJson("Dinner and drinks", "60.00", alice.id(), "30.00", bob.id(), "30.00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(60.00))
                .andExpect(jsonPath("$.splits[0].shareAmount").value(30.00));
        assertThat(balanceOf(alice)).isEqualTo("30");
        assertThat(balanceOf(bob)).isEqualTo("-30");

        perform(bob, get("/api/trips/{t}/balances/settle-up", tripId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].fromUserId").value(bob.id()))
                .andExpect(jsonPath("$[0].toUserId").value(alice.id()))
                .andExpect(jsonPath("$[0].amount").value(30.00));

        // Bob pays Alice back.
        perform(bob, post("/api/trips/{t}/settlements", tripId), "{\"payeeId\":" + alice.id() + ",\"amount\":30.00,\"note\":\"UPI\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payerId").value(bob.id()))
                .andExpect(jsonPath("$.payeeName").value("Alice"))
                .andExpect(jsonPath("$.amount").value(30.00));
        assertThat(balanceOf(alice)).isEqualTo("0");
        assertThat(balanceOf(bob)).isEqualTo("0");
        perform(alice, get("/api/trips/{t}/balances/settle-up", tripId), null)
                .andExpect(jsonPath("$", hasSize(0)));
        perform(alice, get("/api/trips/{t}/settlements", tripId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].note").value("UPI"));

        // Deleting the expense leaves only the settlement: Bob is now owed 30.
        perform(alice, delete("/api/trips/{t}/expenses/{e}", tripId, expenseId), null)
                .andExpect(status().isNoContent());
        perform(alice, get("/api/trips/{t}/expenses/{e}", tripId, expenseId), null)
                .andExpect(status().isNotFound());
        assertThat(balanceOf(alice)).isEqualTo("-30");
        assertThat(balanceOf(bob)).isEqualTo("30");
    }

    @Test
    void expenseAndSettlementCreateNotifications() throws Exception {
        createExpense(alice, expenseJson("Taxi", "40.00", alice.id(), "20.00", bob.id(), "20.00"));
        perform(bob, get("/api/notifications"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'EXPENSE_ADDED')]", hasSize(1)))
                .andExpect(jsonPath("$[0].tripTitle").value("Goa trip"));

        perform(bob, post("/api/trips/{t}/settlements", tripId), "{\"payeeId\":" + alice.id() + ",\"amount\":20.00}")
                .andExpect(status().isCreated());
        perform(alice, get("/api/notifications"), null)
                .andExpect(jsonPath("$[?(@.type == 'SETTLEMENT_RECORDED')]", hasSize(1)));

        perform(alice, get("/api/notifications/unread-count"), null)
                .andExpect(jsonPath("$.unread", greaterThanOrEqualTo(2)));
        perform(alice, patch("/api/notifications/read-all"), null)
                .andExpect(status().isOk());
        perform(alice, get("/api/notifications/unread-count"), null)
                .andExpect(jsonPath("$.unread").value(0));
    }

    @Test
    void invalidExpensesAre400NotServerErrors() throws Exception {
        perform(alice, post("/api/trips/{t}/expenses", tripId),
                expenseJson("Bad split", "100.00", alice.id(), "50.00", bob.id(), "40.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Split total must equal expense amount"));

        TestUser stranger = newUser("Stranger");
        perform(alice, post("/api/trips/{t}/expenses", tripId),
                expenseJson("Outsider", "10.00", alice.id(), "5.00", stranger.id(), "5.00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Split user is not a trip member"));

        perform(alice, post("/api/trips/{t}/expenses", tripId),
                expenseJson("Dup", "10.00", alice.id(), "5.00", alice.id(), "5.00"))
                .andExpect(status().isBadRequest());

        perform(alice, post("/api/trips/{t}/expenses", tripId), "{\"title\":\"x\",\"category\":\"NOT_A_CATEGORY\"}")
                .andExpect(status().isBadRequest());

        perform(bob, post("/api/trips/{t}/settlements", tripId), "{\"payeeId\":" + bob.id() + ",\"amount\":5}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Payer and payee cannot be same user"));
    }

    @Test
    void permissionsOnExpenses() throws Exception {
        Long aliceExpense = createExpense(alice, expenseJson("Hotel", "200.00", alice.id(), "100.00", bob.id(), "100.00"));
        // Bob is a VIEWER and not the payer: cannot edit or delete Alice's expense.
        perform(bob, delete("/api/trips/{t}/expenses/{e}", tripId, aliceExpense), null)
                .andExpect(status().isForbidden());
        // But he can record his own expense, and edit it.
        Long bobExpense = createExpense(bob, expenseJson("Snacks", "10.00", alice.id(), "5.00", bob.id(), "5.00"));
        perform(bob, put("/api/trips/{t}/expenses/{e}", tripId, bobExpense),
                expenseJson("Snacks", "12.00", alice.id(), "6.00", bob.id(), "6.00"))
                .andExpect(status().isOk());
        // Strangers see nothing.
        TestUser stranger = newUser("Nosy");
        perform(stranger, get("/api/trips/{t}/expenses", tripId), null).andExpect(status().isForbidden());
        perform(stranger, get("/api/trips/{t}/balances", tripId), null).andExpect(status().isForbidden());
        perform(stranger, get("/api/trips/{t}/settlements", tripId), null).andExpect(status().isForbidden());
    }

    @Test
    void paidByCanBeAnotherMember() throws Exception {
        perform(alice, post("/api/trips/{t}/expenses", tripId), """
                {"title":"Fuel","category":"TRANSPORT","amount":80,"expenseDate":"2027-01-12","paidById":%d,
                 "splits":[{"userId":%d,"shareAmount":40},{"userId":%d,"shareAmount":40}]}
                """.formatted(bob.id(), alice.id(), bob.id()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paidById").value(bob.id()));
        assertThat(balanceOf(bob)).isEqualTo("40");
    }

    @Test
    void settlementCanBeDeletedByPayer() throws Exception {
        String body = body(perform(bob, post("/api/trips/{t}/settlements", tripId), "{\"payeeId\":" + alice.id() + ",\"amount\":15}")
                .andExpect(status().isCreated()));
        long settlementId = ((Number) JsonPath.read(body, "$.id")).longValue();
        assertThat(balanceOf(bob)).isEqualTo("15");
        perform(bob, delete("/api/trips/{t}/settlements/{s}", tripId, settlementId), null)
                .andExpect(status().isNoContent());
        assertThat(balanceOf(bob)).isEqualTo("0");
    }
}
