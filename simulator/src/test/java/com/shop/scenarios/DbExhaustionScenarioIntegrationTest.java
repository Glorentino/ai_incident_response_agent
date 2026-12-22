package com.shop.scenarios;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLTransientConnectionException;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.shop.TestcontainersConfiguration;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * Switches the scenario on and off through ScenariosEndpoint, and checks the shop breaks and recovers.
 * The endpoint is called directly because the management port doesn't exist in tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DbExhaustionScenarioIntegrationTest {

    private static final String SCENARIO = "db-exhaustion";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScenariosEndpoint scenarios;

    @Autowired
    private MeterRegistry meterRegistry;

    // Runs even when a test fails, so a drained pool can't break the tests after it.
    @AfterEach
    void resetScenarios() {
        scenarios.reset();
    }

    @Test
    void start_takesEveryConnection() throws Exception {
        var response = scenarios.start(SCENARIO);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getBody()).containsEntry(SCENARIO, true);
        assertThat(gauge("hikaricp.connections.active")).isEqualTo(gauge("hikaricp.connections.max"));
    }

    @Test
    void whileActive_ordersFailWithConnectionTimeout() throws Exception {
        scenarios.start(SCENARIO);

        // MockMvc has no error page, so the 500 a real client gets shows up here as the exception itself.
        assertThatThrownBy(this::placeOrder)
            .hasRootCauseInstanceOf(SQLTransientConnectionException.class)
            .rootCause()
            .hasMessageContaining("Connection is not available");
    }

    @Test
    void whileActive_ordersFailWithinTheConnectionTimeout() throws Exception {
        scenarios.start(SCENARIO);

        long startedAt = System.nanoTime();
        assertThatThrownBy(this::placeOrder);
        Duration waited = Duration.ofNanos(System.nanoTime() - startedAt);

        // Guards the 2 second setting: Hikari's default is 30 seconds, which would make failures slow to appear.
        assertThat(waited).isBetween(Duration.ofMillis(1_500), Duration.ofSeconds(5));
    }

    @Test
    void reset_returnsConnectionsAndOrdersWorkAgain() throws Exception {
        scenarios.start(SCENARIO);

        Map<String, Boolean> state = scenarios.reset();

        assertThat(state).containsEntry(SCENARIO, false);
        assertThat(gauge("hikaricp.connections.active")).isLessThan(gauge("hikaricp.connections.max"));
        placeOrder().andExpect(status().isCreated());
    }

    @Test
    void start_twice_isHarmless() throws Exception {
        scenarios.start(SCENARIO);
        scenarios.start(SCENARIO); // already holding every connection, so it must not wait for another

        assertThat(scenarios.active()).containsEntry(SCENARIO, true);
        scenarios.reset();
        placeOrder().andExpect(status().isCreated());
    }

    @Test
    void reset_whenNothingIsActive_isHarmless() throws Exception {
        assertThat(scenarios.reset()).containsEntry(SCENARIO, false);
        placeOrder().andExpect(status().isCreated());
    }

    @Test
    void start_unknownScenario_returns404AndChangesNothing() throws Exception {
        var response = scenarios.start("nope");

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(scenarios.active()).containsEntry(SCENARIO, false);
    }

    private ResultActions placeOrder() throws Exception {
        return mockMvc.perform(post("/api/orders")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "sku": "KEYBOARD-01", "quantity": 1 }
                """));
    }

    private double gauge(String name) {
        return meterRegistry.get(name).gauge().value();
    }
}
