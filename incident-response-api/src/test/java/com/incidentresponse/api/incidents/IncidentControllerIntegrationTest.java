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
import org.springframework.test.web.servlet.ResultActions;

import com.incidentresponse.api.TestcontainersConfiguration;
import com.incidentresponse.api.monitored_services.Environment;
import com.incidentresponse.api.monitored_services.MonitoredService;
import com.incidentresponse.api.monitored_services.MonitoredServiceRepository;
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

    @Autowired
    private MonitoredServiceRepository monitoredServiceRepository;

    private User user;
    private MonitoredService service;

    @BeforeEach
    void createUserAndService() {
        // Random values so tests never collide on the unique constraints, even though they share one database.
        user = userRepository.save(
            new User("Test", "User", "test-" + UUID.randomUUID() + "@example.com", Role.EMPLOYEE));
        service = saveService("payment-service");
    }

    @Test
    void createIncident_returns201AndTheIncident() throws Exception {
        mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody(user.getId(), service.getId(), "MAJOR")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id", notNullValue()))
            .andExpect(jsonPath("$.userId").value(user.getId().toString()))
            .andExpect(jsonPath("$.serviceId").value(service.getId().toString()))
            .andExpect(jsonPath("$.serviceName").value(service.getName()))
            .andExpect(jsonPath("$.environment").value("PRODUCTION"))
            .andExpect(jsonPath("$.severity").value("MAJOR"))
            .andExpect(jsonPath("$.status").value("OPEN"))
            .andExpect(jsonPath("$.createdAt", notNullValue()));
    }

    @Test
    void createdIncident_canBeFetchedById() throws Exception {
        String created = mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody(user.getId(), service.getId(), "CRITICAL")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        mockMvc.perform(get("/api/incidents/{id}", id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(id))
            .andExpect(jsonPath("$.serviceName").value(service.getName()))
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
                .content(createBody(UUID.randomUUID(), service.getId(), "LOW")))
            .andExpect(status().isNotFound());
    }

    @Test
    void createIncident_unknownService_returns404() throws Exception {
        UUID unknownServiceId = UUID.randomUUID();

        mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody(user.getId(), unknownServiceId, "LOW")))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("Service not found: " + unknownServiceId));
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
        String id = createIncident("LOW");

        mockMvc.perform(get("/api/incidents"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", hasItem(id)));
    }

    @Test
    void listIncidents_newestFirst() throws Exception {
        createIncident("LOW");
        String newer = createIncident("LOW");

        mockMvc.perform(get("/api/incidents"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(newer));
    }

    @Test
    void patchIncident_updatesOnlyProvidedFields() throws Exception {
        String id = createIncident("MINOR");

        mockMvc.perform(patch("/api/incidents/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    { "severity": "CRITICAL", "status": "INVESTIGATING" }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.severity").value("CRITICAL"))
            .andExpect(jsonPath("$.status").value("INVESTIGATING"))
            .andExpect(jsonPath("$.serviceId").value(service.getId().toString())); // untouched

        // And the change was actually persisted.
        mockMvc.perform(get("/api/incidents/{id}", id))
            .andExpect(jsonPath("$.severity").value("CRITICAL"));
    }

    @Test
    void patchIncident_canMoveToAnotherService() throws Exception {
        String id = createIncident("MINOR");
        MonitoredService other = saveService("checkout-service");

        mockMvc.perform(patch("/api/incidents/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    { "serviceId": "%s" }
                    """.formatted(other.getId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.serviceId").value(other.getId().toString()))
            .andExpect(jsonPath("$.serviceName").value(other.getName()));
    }

    @Test
    void patchIncident_unknownService_returns404() throws Exception {
        String id = createIncident("MINOR");

        mockMvc.perform(patch("/api/incidents/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    { "serviceId": "%s" }
                    """.formatted(UUID.randomUUID())))
            .andExpect(status().isNotFound());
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

    @Test
    void patchIncident_fullLifecycle_isAllowed() throws Exception {
        String id = createIncident("MAJOR");

        for (String next : new String[] {"INVESTIGATING", "RESOLVED", "CLOSED"}) {
            patchStatus(id, next)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(next));
        }
    }

    @Test
    void patchIncident_invalidTransition_returns409AndChangesNothing() throws Exception {
        String id = createIncident("MINOR");

        // Severity is valid on its own, but must not be saved when the status change is rejected.
        mockMvc.perform(patch("/api/incidents/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    { "severity": "CRITICAL", "status": "CLOSED" }
                    """))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("Cannot move incident from OPEN to CLOSED"));

        mockMvc.perform(get("/api/incidents/{id}", id))
            .andExpect(jsonPath("$.status").value("OPEN"))
            .andExpect(jsonPath("$.severity").value("MINOR"));
    }

    private ResultActions patchStatus(String id, String status) throws Exception {
        return mockMvc.perform(patch("/api/incidents/{id}", id)
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "status": "%s" }
                """.formatted(status)));
    }

    private MonitoredService saveService(String prefix) {
        return monitoredServiceRepository.save(
            new MonitoredService(prefix + "-" + UUID.randomUUID(), Environment.PRODUCTION));
    }

    /** Creates an incident through the API and returns its id. */
    private String createIncident(String severity) throws Exception {
        String created = mockMvc.perform(post("/api/incidents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody(user.getId(), service.getId(), severity)))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private static String createBody(UUID userId, UUID serviceId, String severity) {
        return """
            { "userId": "%s", "serviceId": "%s", "severity": "%s" }
            """.formatted(userId, serviceId, severity);
    }
}
