
package com.stockflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(print = org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
@EnabledIfEnvironmentVariable(named = "STOCKFLOW_POSTGRES_TEST", matches = "true")
class StockFlowPostgresTest {
    private static final String ADMIN = "admin-test@example.invalid";
    private static final String STOCK = "stock@example.invalid";
    private static final String CHEF = "chef@example.invalid";
    private static final String EMPLOYEE = "employe@example.invalid";
    private static final String ADMIN_PASSWORD = UUID.randomUUID().toString();
    private static final String DEMO_PASSWORD = UUID.randomUUID().toString();

    @DynamicPropertySource
    static void demo(DynamicPropertyRegistry properties) {
        properties.add("STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL", () -> ADMIN);
        properties.add("STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD", () -> ADMIN_PASSWORD);
        properties.add("STOCKFLOW_DEMO_ENABLED", () -> true);
        properties.add("STOCKFLOW_DEMO_PASSWORD", () -> DEMO_PASSWORD);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    @Test
    void rendersMainScreensAndPublishesOpenApi() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        for (String url : List.of("/", "/articles", "/articles/new", "/categories", "/categories/new",
                "/suppliers", "/suppliers/new", "/departments", "/stock/movements", "/stock/inventory",
                "/requests/new", "/requests?queue=stock", "/orders/new", "/notifications", "/reports",
                "/admin/users", "/admin/users/new", "/admin/roles", "/admin/audit", "/admin/settings", "/profile")) {
            call(get(url), ADMIN).andExpect(status().isOk());
        }
        call(get("/v3/api-docs"), ADMIN).andExpect(status().isOk()).andExpect(jsonPath("$.paths['/api/orders']").exists());
        call(get("/articles/data").param("draw", "1").param("search[value]", "ramette"), STOCK)
                .andExpect(status().isOk()).andExpect(jsonPath("$.draw").value(1))
                .andExpect(jsonPath("$.data[0].code").value("DEMO-PAP"));
        call(get("/exports/articles.xlsx"), STOCK).andExpect(status().isOk());
        call(get("/exports/articles.pdf"), STOCK).andExpect(status().isOk()).andExpect(content().contentType("application/pdf"));
        assertEquals(3, jdbc.queryForObject("select count(*) from flyway_schema_history where success and version is not null", Integer.class));
    }

    @Test
    void stockApprovalRollsBackThenCompletesOnceAndOrderReceiptLeavesStockUnchanged() throws Exception {
        long article = article("REQUEST-TEST");
        long unavailable = article("REQUEST-EMPTY");
        entry(article, 10);
        call(post("/api/stock/movements").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("articleId", article, "type", "exit", "quantity", 1))), EMPLOYEE)
                .andExpect(status().isForbidden());
        String anotherDepartment = "another@example.invalid";
        long dept = read(call(post("/api/departments").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("code", "OTHER", "name", "Other department"))), ADMIN)
                .andExpect(status().isCreated())).path("id").asLong();
        var chefRole = jdbc.queryForObject("select id from app_role where name='chef-service'", Long.class);
        call(post("/api/users").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of(
                "name", "Other chef", "email", anotherDepartment, "password", DEMO_PASSWORD,
                "active", true, "departmentId", dept, "roleIds", List.of(chefRole)))), ADMIN).andExpect(status().isCreated());

        var submitted = read(call(post("/api/requests").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("priority", "normal", "items", List.of(
                        Map.of("articleId", article, "quantity", 2), Map.of("articleId", unavailable, "quantity", 1))))), EMPLOYEE)
                .andExpect(status().isCreated()));
        long request = submitted.path("summary").path("id").asLong();
        long firstLine = submitted.path("items").get(0).path("id").asLong();
        long secondLine = submitted.path("items").get(1).path("id").asLong();
        assertTrue(firstLine > 0 && secondLine > 0);
        call(get("/api/requests/" + request), anotherDepartment).andExpect(status().isNotFound());
        decision(request, "approve_chef", Map.of(), anotherDepartment).andExpect(status().isNotFound());
        decision(request, "approve_chef", Map.of(), CHEF).andExpect(status().isOk());
        call(get("/requests/" + request), STOCK).andExpect(status().isOk());
        decision(request, "approve_stock", Map.of(), STOCK).andExpect(status().isConflict());
        assertEquals(10, quantity(article));
        assertEquals(0, jdbc.queryForObject("select count(*) from stock_movement where request_id=?", Integer.class, request));
        decision(request, "approve_stock", Map.of(firstLine, 4, secondLine, 0), STOCK).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.status").value("completed"));
        decision(request, "approve_stock", Map.of(), STOCK).andExpect(status().isConflict());
        assertEquals(6, quantity(article));
        call(get("/documents/delivery/" + request), EMPLOYEE).andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"));
        call(get("/documents/delivery/" + request), anotherDepartment).andExpect(status().isNotFound());

        long supplier = jdbc.queryForObject("select id from supplier order by id limit 1", Long.class);
        var order = read(call(post("/api/orders").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("supplierId", supplier,
                        "items", List.of(Map.of("articleId", article, "quantity", 5))))), STOCK).andExpect(status().isCreated()));
        long orderId = order.path("summary").path("id").asLong();
        call(get("/orders/" + orderId), STOCK).andExpect(status().isOk());
        call(get("/api/orders/" + orderId), EMPLOYEE).andExpect(status().isForbidden());
        for (String state : List.of("ordered", "received")) {
            call(post("/api/orders/" + orderId + "/status").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(Map.of("status", state))), STOCK).andExpect(status().isOk());
        }
        assertEquals(6, quantity(article));
    }

    @Test
    void concurrentExitsCannotOverdrawStockAndMutationsRequireCsrf() throws Exception {
        long article = article("CONCURRENT-TEST");
        entry(article, 10);
        var start = new CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var one = executor.submit(() -> withdraw(article, start));
            var two = executor.submit(() -> withdraw(article, start));
            start.countDown();
            assertEquals(List.of(201, 409), java.util.stream.Stream.of(one.get(10, TimeUnit.SECONDS),
                    two.get(10, TimeUnit.SECONDS)).sorted().toList());
        }
        assertEquals(3, quantity(article));
        call(post("/api/stock/movements").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("articleId", article, "type", "exit", "quantity", 1))), STOCK)
                .andExpect(status().isForbidden());
    }

    @Test
    void thymeleafFormBindingSupportsIndexedLinesAndBlankInventoryCounts() throws Exception {
        long article = article("FORM-TEST");
        call(post("/requests").with(csrf()).param("priority", "normal")
                .param("items[0].articleId", Long.toString(article)).param("items[0].quantity", "2"), EMPLOYEE)
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("/requests/*"));
        call(post("/stock/inventory").with(csrf()).param("counts[" + article + "]", ""), STOCK)
                .andExpect(status().is3xxRedirection());
        assertEquals(0, quantity(article));
    }


    @Test
    void roleEditsAndDeactivationTakeEffectInExistingSessions() throws Exception {
        String email = "custom-user@example.invalid";
        var role = read(call(post("/api/roles").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("name", "catalogue-test", "permissions", List.of("articles.view")))),
                ADMIN).andExpect(status().isCreated()));
        long roleId = role.path("id").asLong();
        var account = Map.of("name", "Custom user", "email", email, "password", DEMO_PASSWORD,
                "active", true, "roleIds", List.of(roleId));
        long userId = read(call(post("/api/users").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(account)), ADMIN).andExpect(status().isCreated())).path("id").asLong();
        var signIn = mvc.perform(post("/login").with(csrf()).param("email", email).param("password", DEMO_PASSWORD))
                .andExpect(redirectedUrl("/")).andReturn();
        var session = (org.springframework.mock.web.MockHttpSession) signIn.getRequest().getSession(false);
        assertNotNull(session);
        mvc.perform(get("/api/articles").session(session)).andExpect(status().isOk());

        call(put("/api/roles/" + roleId).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("name", "catalogue-test", "permissions", List.of()))), ADMIN)
                .andExpect(status().isOk());
        mvc.perform(get("/api/articles").session(session)).andExpect(status().isForbidden());

        call(put("/api/users/" + userId).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("name", "Custom user", "email", email,
                        "active", false, "roleIds", List.of(roleId)))), ADMIN).andExpect(status().isOk());
        mvc.perform(get("/api/profile").session(session)).andExpect(status().is4xxClientError());
        assertTrue(session.isInvalid());
        assertEquals(0, jdbc.queryForObject("""
                select count(*) from audit_log where subject_type='user' and subject_id=?
                  and (old_values::text ilike '%password%' or new_values::text ilike '%password%')
                """, Integer.class, userId));
    }

    @Test
    void csvImportPreservesStockAndCategoryCyclesAreRejected() throws Exception {
        long article = article("IMPORT-TEST");
        entry(article, 9);
        var csv = "code;designation;categorie;stock;unite\nIMPORT-TEST;Updated article;Imported category;999;unité\n"
                + ";Invalid row;Another category;1;unité\n";
        var file = new org.springframework.mock.web.MockMultipartFile("file", "articles.csv", "text/csv",
                csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        call(multipart("/articles/import").file(file).with(csrf().asHeader()), STOCK).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("0 créé(s), 1 mis à jour")));
        assertEquals(9, quantity(article));
        long parent = jdbc.queryForObject("select id from category where slug='imported-category'", Long.class);
        long child = read(call(post("/api/categories").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("name", "Child category", "parentId", parent))), STOCK)
                .andExpect(status().isCreated())).path("id").asLong();
        call(put("/api/categories/" + parent).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("name", "Imported category", "parentId", child))), STOCK)
                .andExpect(status().isBadRequest());
    }

    private int withdraw(long article, CountDownLatch start) throws Exception {
        start.await();
        return call(post("/api/stock/movements").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("articleId", article, "type", "exit", "quantity", 7))), STOCK)
                .andReturn().getResponse().getStatus();
    }

    private void entry(long article, int quantity) throws Exception {
        call(post("/api/stock/movements").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("articleId", article, "type", "entry", "quantity", quantity))), STOCK)
                .andExpect(status().isCreated());
    }

    private int quantity(long article) {
        return jdbc.queryForObject("select quantity from stock where article_id=?", Integer.class, article);
    }

    private long article(String code) throws Exception {
        long category = jdbc.queryForObject("select id from category order by id limit 1", Long.class);
        return read(call(post("/api/articles").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("code", code, "designation", code, "categoryId", category,
                        "unit", "unité", "status", "active"))), STOCK).andExpect(status().isCreated())).path("id").asLong();
    }

    private ResultActions decision(long request, String decision, Map<Long, Integer> quantities, String actor) throws Exception {
        return call(post("/api/requests/" + request + "/decision").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("decision", decision, "quantities", quantities))), actor);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String actor) throws Exception {
        return mvc.perform(request.with(httpBasic(actor, actor.equals(ADMIN) ? ADMIN_PASSWORD : DEMO_PASSWORD)));
    }

    private JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }
}
