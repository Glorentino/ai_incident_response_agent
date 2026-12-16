package com.incidentresponse.api.monitored_services;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
        create("   ", "PRODUCTION").andExpect(status().isBadRequest());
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
        create(name, "PROD").andExpect(status().isBadRequest());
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
