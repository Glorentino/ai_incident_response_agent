package com.shop.scenarios;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.shop.TestcontainersConfiguration;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * Switches the latency scenario on and off through ScenariosEndpoint.
 * Unlike db-exhaustion, nothing should fail: requests that touch products just get slow.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ApiLatencyScenarioIntegrationTest {

    private static final String SCENARIO = "api-latency";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScenariosEndpoint scenarios;

    @Autowired
    private SlowQueries slowQueries;

    @Autowired
    private MeterRegistry meterRegistry;

    @AfterEach
    void resetScenarios() {
        scenarios.reset();
    }

    @Test
    void start_turnsOnOnlyThisScenario() throws Exception {
        var response = scenarios.start(SCENARIO);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getBody())
            .containsEntry(SCENARIO, true)
            .containsEntry("db-exhaustion", false);
    }

    @Test
    void whenOff_productQueriesAreFast() throws Exception {
        Duration took = time(() -> getInventory().andExpect(status().isOk()));

        assertThat(took).isLessThan(slowQueries.delay());
    }

    @Test
    void whileActive_inventoryLookupsAreSlowButSucceed() throws Exception {
        scenarios.start(SCENARIO);

        Duration took = time(() -> getInventory().andExpect(status().isOk()));

        // One repository call (findById), so one delay.
        assertThat(took).isGreaterThanOrEqualTo(slowQueries.delay());
    }

    @Test
    void whileActive_ordersAreSlowButStillGetPaid() throws Exception {
        scenarios.start(SCENARIO);

        Duration took = time(() -> placeOrder()
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PAID")));

        // Two repository calls (findById, then reserveStock), so two delays.
        assertThat(took).isGreaterThanOrEqualTo(slowQueries.delay().multipliedBy(2));
    }

    @Test
    void whileActive_slowOrdersHoldAConnectionButDoNotDrainThePool() throws Exception {
        scenarios.start(SCENARIO);

        // Place the order on another thread and look at the pool while it is stuck in the delay.
        CompletableFuture<Void> order = CompletableFuture.runAsync(() -> {
            try {
                placeOrder().andExpect(status().isCreated());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        Thread.sleep(slowQueries.delay().dividedBy(2));

        double active = gauge("hikaricp.connections.active");
        double max = gauge("hikaricp.connections.max");
        order.join();

        // This is the clue that tells "slow" apart from "out of connections".
        assertThat(active).isGreaterThanOrEqualTo(1).isLessThan(max);
    }

    @Test
    void whileActive_requestsThatDoNotTouchProductsStayFast() throws Exception {
        String orderId = JsonPath.read(
            placeOrder().andReturn().getResponse().getContentAsString(), "$.id");
        scenarios.start(SCENARIO);

        // Payments use their own repository, which the aspect doesn't match.
        Duration took = time(() -> mockMvc.perform(get("/api/payments/{orderId}", orderId))
            .andExpect(status().isOk()));

        assertThat(took).isLessThan(slowQueries.delay());
    }

    @Test
    void reset_makesRequestsFastAgain() throws Exception {
        scenarios.start(SCENARIO);

        assertThat(scenarios.reset()).containsEntry(SCENARIO, false);

        Duration took = time(() -> placeOrder().andExpect(status().isCreated()));
        assertThat(took).isLessThan(slowQueries.delay());
    }

    private ResultActions placeOrder() throws Exception {
        return mockMvc.perform(post("/api/orders")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "sku": "KEYBOARD-01", "quantity": 1 }
                """));
    }

    private ResultActions getInventory() throws Exception {
        return mockMvc.perform(get("/api/inventory/KEYBOARD-01"));
    }

    private Duration time(ThrowingRunnable request) throws Exception {
        long startedAt = System.nanoTime();
        request.run();
        return Duration.ofNanos(System.nanoTime() - startedAt);
    }

    private double gauge(String name) {
        return meterRegistry.get(name).gauge().value();
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
