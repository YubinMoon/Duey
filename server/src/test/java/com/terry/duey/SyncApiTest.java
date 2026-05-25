package com.terry.duey;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ApiTestConfig.class)
class SyncApiTest {
    @Autowired MockMvc mockMvc;

    @Autowired JdbcClient jdbcClient;

    @BeforeEach
    void cleanDatabase() {
        jdbcClient.sql("DELETE FROM recurring_templates").update();
        jdbcClient.sql("DELETE FROM todos").update();
        jdbcClient.sql("DELETE FROM categories").update();
        jdbcClient.sql("DELETE FROM users").update();
    }

    @Test
    void syncApi_rejectsUnauthenticatedRequests() throws Exception {
        mockMvc.perform(get("/api/sync/v1/changes")).andExpect(status().isForbidden());
    }

    @Test
    void changesWithoutCursorReturnsFullSnapshot() throws Exception {
        String token = accessToken("valid-google-token");
        postCategory(token, "category-1", "school", "2026-05-05T00:00:00Z");

        mockMvc.perform(get("/api/sync/v1/changes").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serverCursor").isString())
                .andExpect(jsonPath("$.categories[0].id").value("category-1"))
                .andExpect(jsonPath("$.categories[0].name").value("school"));
    }

    @Test
    void changesWithCursorReturnsOnlyChangedRecords() throws Exception {
        String token = accessToken("valid-google-token");
        String cursor =
                postCategoryAndReturnCursor(token, "old-category", "old", "2026-05-07T00:00:00Z");
        postCategory(token, "new-category", "new", "2026-05-05T00:00:00Z");

        mockMvc.perform(
                        get("/api/sync/v1/changes")
                                .param("since", cursor)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories.length()").value(1))
                .andExpect(jsonPath("$.categories[0].id").value("new-category"));
    }

    @Test
    void postChangesPersistsAndReturnsAuthoritativeRecords() throws Exception {
        String token = accessToken("valid-google-token");

        mockMvc.perform(
                        post("/api/sync/v1/changes")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "baseCursor": "2026-05-05T00:00:00Z",
                                          "categories": [
                                            {
                                              "id": "category-1",
                                              "name": "school",
                                              "sortOrder": 0,
                                              "createdAt": "2026-05-05T00:00:00Z",
                                              "updatedAt": "2026-05-05T00:00:00Z"
                                            }
                                          ],
                                          "todos": [
                                            {
                                              "id": "todo-1",
                                              "title": "homework",
                                              "description": "",
                                              "categoryId": "category-1",
                                              "startDate": "2026-05-05",
                                              "endDate": "2026-05-06",
                                              "completed": false,
                                              "displayPolicy": "DATE_RANGE",
                                              "status": "ACTIVE",
                                              "priority": "HIGH",
                                              "originalText": "homework every day",
                                              "recurrenceRule": "RRULE:FREQ=DAILY",
                                              "reminderRule": "P1D",
                                              "completionMode": "CHECK",
                                              "createdAt": "2026-05-05T00:00:00Z",
                                              "updatedAt": "2026-05-05T00:00:00Z"
                                            }
                                          ],
                                          "recurringTemplates": []
                                        }
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serverCursor").isString())
                .andExpect(jsonPath("$.baseCursor").value("2026-05-05T00:00:00Z"))
                .andExpect(jsonPath("$.categories[0].name").value("school"))
                .andExpect(jsonPath("$.todos[0].title").value("homework"))
                .andExpect(jsonPath("$.todos[0].displayPolicy").value("DATE_RANGE"))
                .andExpect(jsonPath("$.todos[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.todos[0].recurrenceRule").value("RRULE:FREQ=DAILY"));

        mockMvc.perform(get("/api/sync/v1/changes").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories[0].id").value("category-1"))
                .andExpect(jsonPath("$.todos[0].id").value("todo-1"))
                .andExpect(jsonPath("$.todos[0].displayPolicy").value("DATE_RANGE"))
                .andExpect(jsonPath("$.todos[0].priority").value("HIGH"));
    }

    @Test
    void postChangesDoesNotOverwriteNewerServerRecord() throws Exception {
        String token = accessToken("valid-google-token");
        postCategory(token, "category-1", "newer", "2026-05-07T00:00:00Z");

        postCategory(token, "category-1", "older", "2026-05-06T00:00:00Z");

        mockMvc.perform(get("/api/sync/v1/changes").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories[0].name").value("newer"))
                .andExpect(jsonPath("$.categories[0].updatedAt").value("2026-05-07T00:00:00Z"));
    }

    @Test
    void newerDeleteAppearsInIncrementalPull() throws Exception {
        String token = accessToken("valid-google-token");
        postCategory(token, "category-1", "school", "2026-05-05T00:00:00Z");

        mockMvc.perform(
                        post("/api/sync/v1/changes")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "categories": [
                                            {
                                              "id": "category-1",
                                              "name": "school",
                                              "sortOrder": 0,
                                              "createdAt": "2026-05-05T00:00:00Z",
                                              "updatedAt": "2026-05-07T00:00:00Z",
                                              "deletedAt": "2026-05-07T00:00:00Z"
                                            }
                                          ],
                                          "todos": [],
                                          "recurringTemplates": []
                                        }
                                        """))
                .andExpect(status().isOk());

        mockMvc.perform(
                        get("/api/sync/v1/changes")
                                .param("since", "2026-05-06T00:00:00Z")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories[0].id").value("category-1"))
                .andExpect(jsonPath("$.categories[0].deletedAt").value("2026-05-07T00:00:00Z"));
    }

    @Test
    void fullSyncAppliesRequestAndReturnsFullSnapshot() throws Exception {
        String token = accessToken("valid-google-token");
        postCategory(token, "existing-category", "existing", "2026-05-05T00:00:00Z");

        mockMvc.perform(
                        post("/api/sync/v1/full")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "categories": [
                                            {
                                              "id": "new-category",
                                              "name": "new",
                                              "sortOrder": 1,
                                              "createdAt": "2026-05-06T00:00:00Z",
                                              "updatedAt": "2026-05-06T00:00:00Z"
                                            }
                                          ],
                                          "todos": [],
                                          "recurringTemplates": []
                                        }
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories.length()").value(2));
    }

    @Test
    void changesOnlyReturnsAuthenticatedUsersRecords() throws Exception {
        String firstUserToken = accessToken("valid-google-token");
        postCategory(firstUserToken, "category-1", "school", "2026-05-05T00:00:00Z");

        jdbcClient
                .sql(
                        """
                        INSERT INTO users (id, google_subject, email, name, created_at, updated_at)
                        VALUES ('other-user', 'other-subject', 'other@example.com', 'Other',
                                '2026-05-05T00:00:00Z', '2026-05-05T00:00:00Z')
                        """)
                .update();
        jdbcClient
                .sql(
                        """
                        INSERT INTO categories (id, user_id, name, sort_order, created_at, updated_at)
                        VALUES ('other-category', 'other-user', 'personal', 0,
                                '2026-05-05T00:00:00Z', '2026-05-05T00:00:00Z')
                        """)
                .update();

        mockMvc.perform(
                        get("/api/sync/v1/changes")
                                .header("Authorization", "Bearer " + firstUserToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories.length()").value(1))
                .andExpect(jsonPath("$.categories[0].name").value("school"));
    }

    private void postCategory(String token, String id, String name, String updatedAt)
            throws Exception {
        postCategoryAndReturnCursor(token, id, name, updatedAt);
    }

    private String postCategoryAndReturnCursor(
            String token, String id, String name, String updatedAt) throws Exception {
        String response =
                mockMvc.perform(
                                post("/api/sync/v1/changes")
                                        .header("Authorization", "Bearer " + token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                        {
                                          "categories": [
                                            {
                                              "id": "%s",
                                              "name": "%s",
                                              "sortOrder": 0,
                                              "createdAt": "2026-05-05T00:00:00Z",
                                              "updatedAt": "%s"
                                            }
                                          ],
                                          "todos": [],
                                          "recurringTemplates": []
                                        }
                                        """
                                                        .formatted(id, name, updatedAt)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return response.split("\"serverCursor\":\"")[1].split("\"")[0];
    }

    private String accessToken(String idToken) throws Exception {
        String response =
                mockMvc.perform(
                                post("/api/auth/google")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"idToken\":\"" + idToken + "\"}"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return response.split("\"accessToken\":\"")[1].split("\"")[0];
    }
}
