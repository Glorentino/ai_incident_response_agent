package com.shop.scenarios;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.shop.TestcontainersConfiguration;
import com.shop.inventory.ProductRepository;
import com.shop.orders.Order;
import com.shop.orders.OrderRepository;
import com.shop.orders.OrderStatus;
import com.shop.payments.PaymentRepository;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * Switches the payment provider outage on and off through ScenariosEndpoint.
 * Orders should fail cleanly (503, stock given back, order marked PAYMENT_FAILED)
 * while the rest of the shop keeps working.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class PaymentOutageScenarioIntegrationTest {

    private static final String SCENARIO = "payment-outage";
    private static final String SKU = "KEYBOARD-01";

    // Matches PaymentProvider.TIMEOUT (package-private there, so not visible from this package).
    private static final Duration PROVIDER_TIMEOUT = Duration.ofSeconds(3);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScenariosEndpoint scenarios;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PaymentRepository paymentRepository;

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
            .containsEntry("db-exhaustion", false)
            .containsEntry("api-latency", false);
    }

    @Test
    void whileActive_ordersFailWith503AfterTheProviderTimeout() throws Exception {
        scenarios.start(SCENARIO);

        long startedAt = System.nanoTime();
        placeOrder()
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.detail").value("Payment provider unavailable, please try again later"));
        Duration took = Duration.ofNanos(System.nanoTime() - startedAt);

        // Slow AND failing: the shop waited the full timeout before giving up.
        assertThat(took).isGreaterThanOrEqualTo(PROVIDER_TIMEOUT);
    }

    @Test
    void whileActive_failedOrderIsCleanedUp() throws Exception {
        scenarios.start(SCENARIO);
        int stockBefore = stock();
        Set<UUID> ordersBefore = orderIds();

        placeOrder().andExpect(status().isServiceUnavailable());

        Order failed = newOrder(ordersBefore);
        // Compensation: the reserved unit went back on the shelf ...
        assertThat(stock()).isEqualTo(stockBefore);
        // ... the order isn't left PENDING forever ...
        assertThat(failed.getStatus()).isEqualTo(OrderStatus.PAYMENT_FAILED);
        // ... and no payment was recorded, because none happened.
        assertThat(paymentRepository.findByOrderId(failed.getId())).isEmpty();
    }

    @Test
    void whileActive_metricsSeparateProviderErrorsFromDeclines() throws Exception {
        scenarios.start(SCENARIO);
        long errorsBefore = providerTimer("ERROR").count();
        double errorSecondsBefore = providerTimer("ERROR").totalTime(TimeUnit.SECONDS);
        double failedOrdersBefore = ordersPlaced("PAYMENT_FAILED").count();

        placeOrder().andExpect(status().isServiceUnavailable());

        assertThat(providerTimer("ERROR").count()).isEqualTo(errorsBefore + 1);
        assertThat(providerTimer("ERROR").totalTime(TimeUnit.SECONDS) - errorSecondsBefore)
            .isGreaterThanOrEqualTo(PROVIDER_TIMEOUT.toSeconds());
        assertThat(ordersPlaced("PAYMENT_FAILED").count()).isEqualTo(failedOrdersBefore + 1);
    }

    @Test
    void whileActive_logsTheProviderErrorWithoutRevealingTheScenario(CapturedOutput output) throws Exception {
        scenarios.start(SCENARIO);

        placeOrder().andExpect(status().isServiceUnavailable());

        assertThat(output)
            .contains("Payment provider error")
            .contains("Payment provider timed out after 3000ms")
            .contains("Order payment failed")
            // The agent has to find the cause from real clues, not from our package name.
            .doesNotContain("com.shop.scenarios");
    }

    @Test
    void whileActive_restOfTheShopKeepsWorking() throws Exception {
        scenarios.start(SCENARIO);

        long startedAt = System.nanoTime();
        mockMvc.perform(get("/api/inventory/{sku}", SKU)).andExpect(status().isOk());
        Duration took = Duration.ofNanos(System.nanoTime() - startedAt);

        assertThat(took).isLessThan(Duration.ofSeconds(1));
    }

    @Test
    void reset_ordersGetPaidAgain() throws Exception {
        scenarios.start(SCENARIO);

        assertThat(scenarios.reset()).containsEntry(SCENARIO, false);

        placeOrder()
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PAID"));
    }

    private ResultActions placeOrder() throws Exception {
        return mockMvc.perform(post("/api/orders")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "sku": "%s", "quantity": 1 }
                """.formatted(SKU)));
    }

    private int stock() {
        return productRepository.findById(SKU).orElseThrow().getStock();
    }

    private Set<UUID> orderIds() {
        return orderRepository.findAll().stream().map(Order::getId).collect(Collectors.toSet());
    }

    // The 503 body has no order id, so find the order that didn't exist before the request.
    private Order newOrder(Set<UUID> before) {
        List<Order> created = orderRepository.findAll().stream()
            .filter(order -> !before.contains(order.getId()))
            .toList();
        assertThat(created).hasSize(1);
        return created.get(0);
    }

    // Created on first use, so a test can read "before" values even if nothing was recorded yet.
    private Timer providerTimer(String status) {
        return meterRegistry.timer("payment.provider", "status", status);
    }

    private Counter ordersPlaced(String status) {
        return meterRegistry.counter("orders.placed", "status", status);
    }
}
