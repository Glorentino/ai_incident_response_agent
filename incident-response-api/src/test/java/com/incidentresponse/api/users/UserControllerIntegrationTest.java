package com.incidentresponse.api.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import com.incidentresponse.api.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;

/**
 * Exercises GET /api/users against a real Postgres started by Testcontainers.
 * The database is shared with other test classes that add their own users,
 * so these tests check the relative order of known users, never the total count.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UserControllerIntegrationTest {

    private static final String URL = "/api/users";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Test
    void getAll_includesSeededUsers() throws Exception {
        String json = getUsersJson();

        List<String> adaRoles = JsonPath.read(json,
            "$[?(@.firstName == 'Ada' && @.lastName == 'Lovelace')].role");
        List<String> graceRoles = JsonPath.read(json,
            "$[?(@.firstName == 'Grace' && @.lastName == 'Hopper')].role");

        assertThat(adaRoles).containsExactly("ADMIN");
        assertThat(graceRoles).containsExactly("EMPLOYEE");
    }

    @Test
    void getAll_sortsByFirstNameThenLastName() throws Exception {
        // Same first name, so only the last name can decide their order.
        // Saved in the "wrong" order to prove the sort comes from the query, not insertion order.
        User brown = save("Zoe", "Brown");
        User adams = save("Zoe", "Adams");

        String json = getUsersJson();
        List<String> ids = JsonPath.read(json, "$[*].id");
        List<String> firstNames = JsonPath.read(json, "$[*].firstName");

        assertThat(firstNames.indexOf("Ada"))
            .isLessThan(firstNames.indexOf("Alan"))
            .isLessThan(firstNames.indexOf("Grace"));
        assertThat(ids.indexOf(adams.getId().toString()))
            .isGreaterThanOrEqualTo(0)
            .isLessThan(ids.indexOf(brown.getId().toString()));
    }

    @Test
    void getAll_doesNotExposeEmail() throws Exception {
        mockMvc.perform(get(URL))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").exists())
            // $[*] checks every user, so a future change can't leak emails for some of them.
            .andExpect(jsonPath("$[*].email").doesNotExist());
    }

    private String getUsersJson() throws Exception {
        return mockMvc.perform(get(URL))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }

    private User save(String firstName, String lastName) {
        // Unique email, because the column is UNIQUE and the database outlives one test.
        return userRepository.save(new User(
            firstName, lastName, "user-" + UUID.randomUUID() + "@example.com", Role.EMPLOYEE));
    }
}
