package com.incidentresponse.api.monitored_services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.incidentresponse.api.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;

/** Exercises the monitored service API end to end against a real Postgres started by Testcontainers. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MonitoredServiceControllerIntegrationTest {

    private static final String URL = "/api/monitored_services";

    @Autowired
    private MockMvc mockMvc;

    private String name;

    @BeforeEach
    void uniqueName() {
        // Tests share one database, so a fixed name would collide on the (name, environment) constraint.
        name = "payment-service-" + UUID.randomUUID();
    }

    @Test
    void create_returns201AndTheService() throws Exception {
        create(name, "PRODUCTION")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id", notNullValue()))
            .andExpect(jsonPath("$.name").value(name))
            .andExpect(jsonPath("$.environment").value("PRODUCTION"))
            .andExpect(jsonPath("$.createdAt", notNullValue()))
            .andExpect(jsonPath("$.updatedAt", notNullValue()));
    }

    @Test
    void create_duplicateNameAndEnvironment_returns409() throws Exception {
        create(name, "PRODUCTION").andExpect(status().isCreated());

        create(name, "PRODUCTION")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.detail", containsString(name)));
    }

    @Test
    void create_sameNameInDifferentEnvironment_returns201() throws Exception {
        create(name, "PRODUCTION").andExpect(status().isCreated());
        create(name, "STAGING").andExpect(status().isCreated());
    }

    @Test
    void create_blankName_returns400() throws Exception {
        create("   ", "PRODUCTION")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Validation failed"))
            .andExpect(jsonPath("$.errors.name").value("must not be blank"));
    }

    @Test
    void create_nameTooLong_returns400() throws Exception {
        create("a".repeat(256), "PRODUCTION")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.name", notNullValue()));
    }

    @Test
    void create_missingEnvironment_returns400() throws Exception {
        mockMvc.perform(post(URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    { "name": "%s" }
                    """.formatted(name)))
            .andExpect(status().isBadRequest());
    }

    @Test
    void create_unknownEnvironment_returns400() throws Exception {
        create(name, "PROD")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.environment")
                .value("must be one of [DEVELOPMENT, STAGING, PRODUCTION]"));
    }

    @Test
    void create_malformedJson_returns400() throws Exception {
        mockMvc.perform(post(URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ not json"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void create_sameServiceSimultaneously_onlyOneSucceeds() throws Exception {
        int requests = 8;
        CyclicBarrier startTogether = new CyclicBarrier(requests);
        Callable<Integer> request = () -> {
            startTogether.await(10, TimeUnit.SECONDS);
            return create(name, "PRODUCTION").andReturn().getResponse().getStatus();
        };

        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
            for (Future<Integer> result : pool.invokeAll(Collections.nCopies(requests, request))) {
                statuses.add(result.get());
            }
        }

        assertThat(statuses).containsOnly(201, 409);
        assertThat(statuses).containsOnlyOnce(201);
    }

    @Test
    void createdService_canBeFetchedById() throws Exception {
        String id = createAndGetId(name, "DEVELOPMENT");

        mockMvc.perform(get(URL + "/{id}", id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(id))
            .andExpect(jsonPath("$.name").value(name))
            .andExpect(jsonPath("$.environment").value("DEVELOPMENT"));
    }

    @Test
    void getById_unknownId_returns404() throws Exception {
        mockMvc.perform(get(URL + "/{id}", UUID.randomUUID()))
            .andExpect(status().isNotFound());
    }

    @Test
    void list_includesCreatedService() throws Exception {
        String id = createAndGetId(name, "PRODUCTION");

        mockMvc.perform(get(URL))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", hasItem(id)));
    }

    // --- integrations: where the agent finds the service's data ---

    @Test
    void create_withIntegrations_returnsThem() throws Exception {
        create("""
            { "name": "%s", "environment": "PRODUCTION",
              "integrations": { "logService": "payments", "metricsJob": "payments-api", "githubRepository": "acme/payments" } }
            """.formatted(name))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.integrations.logService").value("payments"))
            .andExpect(jsonPath("$.integrations.metricsJob").value("payments-api"))
            .andExpect(jsonPath("$.integrations.githubRepository").value("acme/payments"));
    }

    @Test
    void create_withoutIntegrations_returnsThemEmpty() throws Exception {
        String id = createAndGetId(name, "PRODUCTION");

        // Read back from the database, where all three columns are null
        mockMvc.perform(get(URL + "/{id}", id))
            .andExpect(jsonPath("$.integrations.logService").value(nullValue()))
            .andExpect(jsonPath("$.integrations.metricsJob").value(nullValue()))
            .andExpect(jsonPath("$.integrations.githubRepository").value(nullValue()));
    }

    @Test
    void create_repositoryNotOwnerSlashName_returns400() throws Exception {
        create("""
            { "name": "%s", "environment": "PRODUCTION", "integrations": { "githubRepository": "payments" } }
            """.formatted(name))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors['integrations.githubRepository']")
                .value("must be owner/name, for example Glorentino/shop-service"));
    }

    @Test
    void updateIntegrations_replacesThem() throws Exception {
        String id = createAndGetId(name, "PRODUCTION");

        updateIntegrations(id, """
            { "logService": "payments", "metricsJob": "payments-api", "githubRepository": "acme/payments" }
            """)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.integrations.githubRepository").value("acme/payments"));

        mockMvc.perform(get(URL + "/{id}", id))
            .andExpect(jsonPath("$.integrations.logService").value("payments"))
            .andExpect(jsonPath("$.integrations.metricsJob").value("payments-api"))
            .andExpect(jsonPath("$.integrations.githubRepository").value("acme/payments"));
    }

    @Test
    void updateIntegrations_fieldLeftOut_isCleared() throws Exception {
        String id = createAndGetId(name, "PRODUCTION");
        updateIntegrations(id, """
            { "logService": "payments", "metricsJob": "payments-api", "githubRepository": "acme/payments" }
            """).andExpect(status().isOk());

        updateIntegrations(id, """
            { "logService": "payments" }
            """).andExpect(status().isOk());

        mockMvc.perform(get(URL + "/{id}", id))
            .andExpect(jsonPath("$.integrations.logService").value("payments"))
            .andExpect(jsonPath("$.integrations.metricsJob").value(nullValue()))
            .andExpect(jsonPath("$.integrations.githubRepository").value(nullValue()));
    }

    /** These values end up inside LogQL and PromQL queries, so quotes and braces are refused. */
    @Test
    void updateIntegrations_valueThatCouldChangeAQuery_returns400() throws Exception {
        String id = createAndGetId(name, "PRODUCTION");

        updateIntegrations(id, """
            { "logService": "shop\\"} or {job=~\\".+" }
            """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.logService").value("may contain only letters, digits, '.', '_' and '-'"));
    }

    @Test
    void updateIntegrations_emptyValue_returns400() throws Exception {
        String id = createAndGetId(name, "PRODUCTION");

        updateIntegrations(id, """
            { "metricsJob": "" }
            """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.metricsJob", notNullValue()));
    }

    @Test
    void updateIntegrations_unknownId_returns404() throws Exception {
        updateIntegrations(UUID.randomUUID().toString(), "{}")
            .andExpect(status().isNotFound());
    }

    /** V8 adds the simulator's shop, so a fresh stack can be investigated without setting anything up. */
    @Test
    void theDemoShop_isThereWithItsIntegrations() throws Exception {
        mockMvc.perform(get(URL))
            .andExpect(jsonPath("$[?(@.name == 'shop')].environment").value(contains("PRODUCTION")))
            .andExpect(jsonPath("$[?(@.name == 'shop')].integrations.logService").value(contains("shop")))
            .andExpect(jsonPath("$[?(@.name == 'shop')].integrations.metricsJob").value(contains("shop")))
            .andExpect(jsonPath("$[?(@.name == 'shop')].integrations.githubRepository").value(contains("Glorentino/shop-service")));
    }

    private ResultActions updateIntegrations(String id, String body) throws Exception {
        return mockMvc.perform(put(URL + "/{id}/integrations", id)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(post(URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private ResultActions create(String name, String environment) throws Exception {
        return mockMvc.perform(post(URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "name": "%s", "environment": "%s" }
                """.formatted(name, environment)));
    }

    private String createAndGetId(String name, String environment) throws Exception {
        String body = create(name, environment)
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }
}
