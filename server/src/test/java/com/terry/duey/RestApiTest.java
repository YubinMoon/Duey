package com.terry.duey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
class RestApiTest {
    @Autowired MockMvc mockMvc;

    @Autowired JdbcClient jdbcClient;

    @BeforeEach
    void cleanDatabase() {
        jdbcClient.sql("DELETE FROM idempotency_keys").update();
        jdbcClient.sql("DELETE FROM recurring_templates").update();
        jdbcClient.sql("DELETE FROM todos").update();
        jdbcClient.sql("DELETE FROM categories").update();
        jdbcClient.sql("DELETE FROM users").update();
    }

    @Test
    void apiV1RejectsUnauthenticatedRequestsWithUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/todos")).andExpect(status().isUnauthorized());
    }

    @Test
    void meReturnsAuthenticatedUser() throws Exception {
        String token = accessToken();

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("test@example.com"))
                .andExpect(jsonPath("$.data.name").value("Test User"));
    }

    @Test
    void openApiDocsArePublicAndDocumentBearerAuth() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(
                        jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
    }

    @Test
    void categoryCrudSupportsIdempotentCreateAndSoftDelete() throws Exception {
        String token = accessToken();
        String firstResponse =
                mockMvc.perform(
                                post("/api/v1/categories")
                                        .header("Authorization", "Bearer " + token)
                                        .header("Idempotency-Key", "category-key-1")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {"name":"school","sortOrder":2}
                                                """))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.name").value("school"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String firstId = jsonValue(firstResponse, "id");

        String secondResponse =
                mockMvc.perform(
                                post("/api/v1/categories")
                                        .header("Authorization", "Bearer " + token)
                                        .header("Idempotency-Key", "category-key-1")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {"name":"different","sortOrder":9}
                                                """))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertEquals(firstId, jsonValue(secondResponse, "id"));
        assertEquals(
                1, jdbcClient.sql("SELECT COUNT(*) FROM categories").query(Integer.class).single());

        mockMvc.perform(
                        patch("/api/v1/categories/" + firstId)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"name":"school updated","sortOrder":1}
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("school updated"));

        mockMvc.perform(
                        delete("/api/v1/categories/" + firstId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deletedAt").isNotEmpty());

        mockMvc.perform(
                        get("/api/v1/categories")
                                .param("includeDeleted", "true")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].deletedAt").isNotEmpty());
    }

    @Test
    void duplicateCategoryNameReturnsConflict() throws Exception {
        String token = accessToken();
        createCategory(token, "school");

        mockMvc.perform(
                        post("/api/v1/categories")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"name":"school","sortOrder":1}
                                        """))
                .andExpect(status().isConflict());
    }

    @Test
    void todoSearchCrudAndSyncVisibilityWork() throws Exception {
        String token = accessToken();
        String categoryId = createCategory(token, "school");
        String todoResponse =
                mockMvc.perform(
                                post("/api/v1/todos")
                                        .header("Authorization", "Bearer " + token)
                                        .header("Idempotency-Key", "todo-key-1")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {
                                                  "title":"math homework",
                                                  "description":"chapter 3",
                                                  "categoryId":"%s",
                                                  "startDate":"2026-06-02",
                                                  "endDate":"2026-06-04",
                                                  "priority":"HIGH"
                                                }
                                                """
                                                        .formatted(categoryId)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.priority").value("HIGH"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String todoId = jsonValue(todoResponse, "id");

        mockMvc.perform(
                        get("/api/v1/todos")
                                .param("from", "2026-06-03")
                                .param("to", "2026-06-03")
                                .param("categoryId", categoryId)
                                .param("q", "math")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.total").value(1))
                .andExpect(jsonPath("$.data[0].id").value(todoId));

        mockMvc.perform(
                        patch("/api/v1/todos/" + todoId)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"completed":true,"status":"COMPLETED"}
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completed").value(true))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        mockMvc.perform(get("/api/sync/v1/changes").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.todos[0].id").value(todoId))
                .andExpect(jsonPath("$.todos[0].completed").value(true));
    }

    @Test
    void todoValidationRejectsInvalidPayload() throws Exception {
        String token = accessToken();

        mockMvc.perform(
                        post("/api/v1/todos")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"title":"","startDate":"2026-06-02"}
                                        """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void categoryDeleteClearsTodoAndTemplateReferences() throws Exception {
        String token = accessToken();
        String categoryId = createCategory(token, "school");
        String todoId = createTodo(token, categoryId, "essay");
        String templateId = createRecurringTemplate(token, categoryId);

        mockMvc.perform(
                        delete("/api/v1/categories/" + categoryId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/todos/" + todoId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categoryId").doesNotExist());
        assertEquals(
                null,
                jdbcClient
                        .sql("SELECT category_id FROM recurring_templates WHERE id = :id")
                        .param("id", templateId)
                        .query(String.class)
                        .optional()
                        .orElse(null));
    }

    @Test
    void recurringTemplateCreateUpdateDeleteManagesGeneratedTodos() throws Exception {
        String token = accessToken();
        String templateResponse =
                mockMvc.perform(
                                post("/api/v1/recurring-templates")
                                        .header("Authorization", "Bearer " + token)
                                        .header("Idempotency-Key", "template-key-1")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {
                                                  "title":"repeat",
                                                  "description":"generated",
                                                  "repeatStartDate":"2026-01-01",
                                                  "repeatEndDate":"2026-12-31",
                                                  "repeatType":"DAILY",
                                                  "periodLengthDays":2
                                                }
                                                """))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.lastGeneratedUntil").isNotEmpty())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String templateId = jsonValue(templateResponse, "id");
        int initialGeneratedCount = generatedTodoCount(templateId, false);
        assertTrue(initialGeneratedCount > 0);

        mockMvc.perform(
                        patch("/api/v1/recurring-templates/" + templateId)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"title":"repeat updated","periodLengthDays":1}
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("repeat updated"));
        assertTrue(generatedTodoCount(templateId, true) >= initialGeneratedCount);
        assertTrue(activeGeneratedTodosWithTitle(templateId, "repeat updated") > 0);

        String completedTodoId =
                jdbcClient
                        .sql(
                                """
                                SELECT id FROM todos
                                WHERE recurring_template_id = :templateId AND deleted_at IS NULL
                                LIMIT 1
                                """)
                        .param("templateId", templateId)
                        .query(String.class)
                        .single();
        jdbcClient
                .sql("UPDATE todos SET is_completed = 1 WHERE id = :id")
                .param("id", completedTodoId)
                .update();

        mockMvc.perform(
                        delete("/api/v1/recurring-templates/" + templateId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deletedAt").isNotEmpty());

        assertEquals(
                0,
                jdbcClient
                        .sql(
                                """
                                SELECT COUNT(*) FROM todos
                                WHERE recurring_template_id = :templateId AND deleted_at IS NULL
                                """)
                        .param("templateId", templateId)
                        .query(Integer.class)
                        .single());
        assertEquals(
                null,
                jdbcClient
                        .sql("SELECT recurring_template_id FROM todos WHERE id = :id")
                        .param("id", completedTodoId)
                        .query(String.class)
                        .optional()
                        .orElse(null));
    }

    @Test
    void recordsAreIsolatedPerAuthenticatedUser() throws Exception {
        String firstToken = accessToken();
        createCategory(firstToken, "first");

        jdbcClient
                .sql(
                        """
                        INSERT INTO users (id, google_subject, email, name, created_at, updated_at)
                        VALUES ('other-user', 'other-subject', 'other@example.com', 'Other',
                                '2026-06-01T00:00:00Z', '2026-06-01T00:00:00Z')
                        """)
                .update();
        jdbcClient
                .sql(
                        """
                        INSERT INTO categories (
                            id, user_id, name, sort_order, created_at, updated_at
                        ) VALUES (
                            'other-category', 'other-user', 'other', 0,
                            '2026-06-01T00:00:00Z', '2026-06-01T00:00:00Z'
                        )
                        """)
                .update();

        mockMvc.perform(get("/api/v1/categories").header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.total").value(1))
                .andExpect(jsonPath("$.data[0].name").value("first"));
    }

    private String createCategory(String token, String name) throws Exception {
        String response =
                mockMvc.perform(
                                post("/api/v1/categories")
                                        .header("Authorization", "Bearer " + token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {"name":"%s","sortOrder":0}
                                                """
                                                        .formatted(name)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return jsonValue(response, "id");
    }

    private String createTodo(String token, String categoryId, String title) throws Exception {
        String response =
                mockMvc.perform(
                                post("/api/v1/todos")
                                        .header("Authorization", "Bearer " + token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {
                                                  "title":"%s",
                                                  "categoryId":"%s",
                                                  "startDate":"2026-06-02"
                                                }
                                                """
                                                        .formatted(title, categoryId)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return jsonValue(response, "id");
    }

    private String createRecurringTemplate(String token, String categoryId) throws Exception {
        String response =
                mockMvc.perform(
                                post("/api/v1/recurring-templates")
                                        .header("Authorization", "Bearer " + token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {
                                                  "title":"repeat",
                                                  "description":"",
                                                  "categoryId":"%s",
                                                  "repeatStartDate":"2026-01-01",
                                                  "repeatEndDate":"2026-12-31",
                                                  "repeatType":"WEEKLY",
                                                  "weeklyDays":["MONDAY"],
                                                  "periodLengthDays":1
                                                }
                                                """
                                                        .formatted(categoryId)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return jsonValue(response, "id");
    }

    private int generatedTodoCount(String templateId, boolean includeDeleted) {
        return jdbcClient
                .sql(
                        """
                        SELECT COUNT(*) FROM todos
                        WHERE recurring_template_id = :templateId %s
                        """
                                .formatted(includeDeleted ? "" : "AND deleted_at IS NULL"))
                .param("templateId", templateId)
                .query(Integer.class)
                .single();
    }

    private int activeGeneratedTodosWithTitle(String templateId, String title) {
        return jdbcClient
                .sql(
                        """
                        SELECT COUNT(*) FROM todos
                        WHERE recurring_template_id = :templateId
                            AND title = :title
                            AND deleted_at IS NULL
                        """)
                .param("templateId", templateId)
                .param("title", title)
                .query(Integer.class)
                .single();
    }

    private String accessToken() throws Exception {
        String response =
                mockMvc.perform(
                                post("/api/auth/google")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"idToken\":\"valid-google-token\"}"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return jsonValue(response, "accessToken");
    }

    private String jsonValue(String json, String fieldName) {
        String needle = "\"" + fieldName + "\":\"";
        int start = json.indexOf(needle);
        assertNotEquals(-1, start, "Missing JSON field " + fieldName + " in " + json);
        int valueStart = start + needle.length();
        return json.substring(valueStart, json.indexOf('"', valueStart));
    }
}
