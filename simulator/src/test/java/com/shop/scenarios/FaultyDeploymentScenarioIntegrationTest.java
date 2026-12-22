package com.shop.scenarios;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.info.Info;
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
import com.shop.platform.Release;
import com.shop.platform.ReleaseInfoContributor;

/**
 * Switches the faulty deployment on (deploys 1.4.1) and off (rolls back to 1.4.0) through ScenariosEndpoint.
 * 1.4.1 ships a discount feature that crashes for products missing from its discount table.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class FaultyDeploymentScenarioIntegrationTest {

    private static final String SCENARIO = "faulty-deployment";

    // Seeded by V1__create_shop_tables.sql
    private static final long KEYBOARD_PRICE = 8999;
    private static final long MOUSE_PRICE = 3999;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScenariosEndpoint scenarios;

    @Autowired
    private Release release;

    @Autowired
    private ReleaseInfoContributor releaseInfo;

    @Autowired
    private ProductRepository productRepository;

    @AfterEach
    void resetScenarios() {
        scenarios.reset();
    }

    @Test
    void start_deploysTheNewVersion() throws Exception {
        var response = scenarios.start(SCENARIO);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getBody())
            .containsEntry(SCENARIO, true)
            .containsEntry("db-exhaustion", false)
            .containsEntry("api-latency", false)
            .containsEntry("payment-outage", false);
        assertThat(releaseDetails())
            .containsEntry("version", "1.4.1")
            .containsEntry("previousVersion", "1.4.0");
    }

    @Test
    void beforeTheDeploy_everyProductSellsAtFullPrice() throws Exception {
        assertThat(releaseDetails()).containsEntry("version", "1.4.0");

        placeOrder("KEYBOARD-01").andExpect(jsonPath("$.totalCents").value(KEYBOARD_PRICE));
        placeOrder("MONITOR-01").andExpect(status().isCreated());
    }

    @Test
    void afterTheDeploy_productsInTheDiscountTableGetDiscounted() throws Exception {
        scenarios.start(SCENARIO);

        // The new feature works for the products it knows about, which is what makes the bug easy to miss.
        placeOrder("KEYBOARD-01")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PAID"))
            .andExpect(jsonPath("$.totalCents").value(KEYBOARD_PRICE - KEYBOARD_PRICE * 10 / 100));
        placeOrder("MOUSE-01")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.totalCents").value(MOUSE_PRICE - MOUSE_PRICE * 15 / 100));
    }

    @Test
    void afterTheDeploy_productsMissingFromTheTableCrash() throws Exception {
        scenarios.start(SCENARIO);

        // MockMvc has no error page, so the 500 a real client gets shows up here as the exception itself.
        assertThatThrownBy(() -> placeOrder("MONITOR-01"))
            .rootCause()
            .isInstanceOf(NullPointerException.class)
            .hasMessageContaining("java.util.Map.get(Object)");
    }

    @Test
    void afterTheDeploy_theCrashLeavesStockUntouched() throws Exception {
        scenarios.start(SCENARIO);
        int stockBefore = stock("MONITOR-01");

        assertThatThrownBy(() -> placeOrder("MONITOR-01"));

        // The bug throws inside the reservation transaction, so the reservation rolls back on its own.
        assertThat(stock("MONITOR-01")).isEqualTo(stockBefore);
    }

    @Test
    void theDeployIsLoggedWithoutRevealingTheScenario(CapturedOutput output) throws Exception {
        scenarios.start(SCENARIO);

        assertThat(output)
            .contains("Deployment completed")
            .contains("com.shop.platform.Release")
            .contains("\"version\":\"1.4.1\"")
            .contains("\"previousVersion\":\"1.4.0\"")
            .doesNotContain("com.shop.scenarios");
    }

    @Test
    void reset_rollsBackAndEveryProductSellsAgain(CapturedOutput output) throws Exception {
        scenarios.start(SCENARIO);
        Instant deployedAt = release.current().deployedAt();

        assertThat(scenarios.reset()).containsEntry(SCENARIO, false);

        // A rollback is just another deployment, so it's recorded like one.
        assertThat(releaseDetails())
            .containsEntry("version", "1.4.0")
            .containsEntry("previousVersion", "1.4.1");
        assertThat(release.current().deployedAt()).isAfterOrEqualTo(deployedAt);
        assertThat(output).contains("\"version\":\"1.4.0\"");

        placeOrder("KEYBOARD-01").andExpect(jsonPath("$.totalCents").value(KEYBOARD_PRICE));
        placeOrder("MONITOR-01").andExpect(status().isCreated());
    }

    @Test
    void start_twice_deploysOnlyOnce(CapturedOutput output) throws Exception {
        scenarios.start(SCENARIO);
        scenarios.start(SCENARIO);

        assertThat(countOccurrences(output.toString(), "Deployment completed")).isEqualTo(1);
        assertThat(releaseDetails()).containsEntry("previousVersion", "1.4.0");
    }

    @Test
    void reset_whenAlreadyOnTheStableVersion_deploysNothing(CapturedOutput output) {
        scenarios.reset();

        assertThat(output).doesNotContain("Deployment completed");
        assertThat(release.isStable()).isTrue();
    }

    private ResultActions placeOrder(String sku) throws Exception {
        return mockMvc.perform(post("/api/orders")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "sku": "%s", "quantity": 1 }
                """.formatted(sku)));
    }

    private int stock(String sku) {
        return productRepository.findById(sku).orElseThrow().getStock();
    }

    // /actuator/info lives on the management port, which doesn't exist in tests,
    // so ask the contributor for the same details the endpoint would show.
    @SuppressWarnings("unchecked")
    private Map<String, Object> releaseDetails() {
        Info.Builder builder = new Info.Builder();
        releaseInfo.contribute(builder);
        return (Map<String, Object>) builder.build().get("release");
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) {
            count++;
        }
        return count;
    }
}
