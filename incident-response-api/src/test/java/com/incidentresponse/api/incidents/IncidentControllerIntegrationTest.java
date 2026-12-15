package com.incidentresponse.api.incidents;

import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

import com.incidentresponse.api.TestcontainersConfiguration;
import com.incidentresponse.api.users.Role;
import com.incidentresponse.api.users.User;
import com.incidentresponse.api.users.UserRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * Exercises the incident API end to end: HTTP -> controller -> service -> JPA -> real Postgres
 * (started by Testcontainers, schema created by the Flyway migrations).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class IncidentControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    private User user;

    @BeforeEach
    void createUser() {
        // Random email so tests never collide on the unique constraint, even though they share one database.
        user = userRepository.save(
            new User("Test", "User", "test-" + UUID.randomUUID() + "@example.com", Role.EMPLOYEE));
    }

    @Test
    void createIncident_returns201AndTheIncident() throws Exception {
        mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody(user.getId(), "payment-service", "MAJOR")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id", notNullValue()))
            .andExpect(jsonPath("$.userId").value(user.getId().toString()))
            .andExpect(jsonPath("$.service").value("payment-service"))
            .andExpect(jsonPath("$.severity").value("MAJOR"))
            .andExpect(jsonPath("$.status").value("NOT_STARTED"))
            .andExpect(jsonPath("$.createdAt", notNullValue()));
    }

    @Test
    void createdIncident_canBeFetchedById() throws Exception {
        String created = mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody(user.getId(), "checkout-service", "CRITICAL")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        mockMvc.perform(get("/api/incidents/{id}", id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(id))
            .andExpect(jsonPath("$.service").value("checkout-service"))
            .andExpect(jsonPath("$.severity").value("CRITICAL"));
    }

    @Test
    void getIncident_unknownId_returns404() throws Exception {
        mockMvc.perform(get("/api/incidents/{id}", UUID.randomUUID()))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void getIncident_malformedId_returns400() throws Exception {
        mockMvc.perform(get("/api/incidents/{id}", "not-a-uuid"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void createIncident_unknownUser_returns404() throws Exception {
        mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody(UUID.randomUUID(), "payment-service", "LOW")))
            .andExpect(status().isNotFound());
    }

    @Test
    void createIncident_missingService_returns400() throws Exception {
        String body = """
            { "userId": "%s", "severity": "LOW" }
            """.formatted(user.getId());

        mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isBadRequest());
    }

    @Test
    void listIncidents_includesCreatedIncident() throws Exception {
        String id = createIncident("search-service", "LOW");

        mockMvc.perform(get("/api/incidents"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", hasItem(id)));
    }

    @Test
    void listIncidents_newestFirst() throws Exception {
        createIncident("older-service", "LOW");
        String newer = createIncident("newer-service", "LOW");

        mockMvc.perform(get("/api/incidents"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(newer));
    }

    @Test
    void patchIncident_updatesOnlyProvidedFields() throws Exception {
        String id = createIncident("payment-service", "MINOR");

        mockMvc.perform(patch("/api/incidents/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    { "severity": "CRITICAL", "status": "IN_PROGRESS" }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.severity").value("CRITICAL"))
            .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
            .andExpect(jsonPath("$.service").value("payment-service")); // untouched

        // And the change was actually persisted.
        mockMvc.perform(get("/api/incidents/{id}", id))
            .andExpect(jsonPath("$.severity").value("CRITICAL"));
    }

    @Test
    void patchIncident_blankService_returns400() throws Exception {
        String id = createIncident("payment-service", "MINOR");

        mockMvc.perform(patch("/api/incidents/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    { "service": "   " }
                    """))
            .andExpect(status().isBadRequest());
    }

    @Test
    void patchIncident_unknownId_returns404() throws Exception {
        mockMvc.perform(patch("/api/incidents/{id}", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    { "severity": "LOW" }
                    """))
            .andExpect(status().isNotFound());
    }

    /** Creates an incident through the API and returns its id. */
    private String createIncident(String service, String severity) throws Exception {
        String created = mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody(user.getId(), service, severity)))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private static String createBody(UUID userId, String service, String severity) {
        return """
            { "userId": "%s", "service": "%s", "severity": "%s" }
            """.formatted(userId, service, severity);
    }
}
