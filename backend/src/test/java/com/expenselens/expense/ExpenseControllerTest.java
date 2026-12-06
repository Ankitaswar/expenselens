package com.expenselens.expense;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.expenselens.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;

/**
 * Calls the real API (controller → service → repository → Postgres in a container).
 * {@code @Transactional}: every test is rolled back, so tests never see each other's data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class ExpenseControllerTest {

    private static final long FOOD = 1;       // seeded in V2__seed_defaults.sql
    private static final long TRANSPORT = 3;

    @Autowired
    MockMvc mvc;

    @Test
    void createThenGet() throws Exception {
        long id = create("450.5", "Zomato", FOOD, "2026-11-14");

        mvc.perform(get("/api/v1/expenses/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(450.50))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.categoryName").value("Food & Dining"))
                .andExpect(jsonPath("$.source").value("MANUAL"));
    }

    @Test
    void createReturns201WithLocation() throws Exception {
        mvc.perform(post("/api/v1/expenses").contentType(MediaType.APPLICATION_JSON)
                        .content(body("100", "Uber", TRANSPORT, "2026-11-01")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/v1/expenses/")));
    }

    @Test
    void invalidBodyReturns400WithEveryBadField() throws Exception {
        String bad = """
                {"amount": -5, "merchant": "", "categoryId": 1, "spentOn": "2099-01-01", "currency": "rupees"}
                """;
        mvc.perform(post("/api/v1/expenses").contentType(MediaType.APPLICATION_JSON).content(bad))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").exists())
                .andExpect(jsonPath("$.errors.merchant").exists())
                .andExpect(jsonPath("$.errors.spentOn").exists())
                .andExpect(jsonPath("$.errors.currency").exists());
    }

    @Test
    void unknownCategoryReturns400() throws Exception {
        mvc.perform(post("/api/v1/expenses").contentType(MediaType.APPLICATION_JSON)
                        .content(body("10", "X", 999, "2026-11-01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown categoryId 999"));
    }

    @Test
    void updateReplacesFields() throws Exception {
        long id = create("100", "Zomato", FOOD, "2026-11-14");

        mvc.perform(put("/api/v1/expenses/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(body("120", "Uber", TRANSPORT, "2026-11-15")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(120.00))
                .andExpect(jsonPath("$.merchant").value("Uber"))
                .andExpect(jsonPath("$.categoryName").value("Transport"));
    }

    @Test
    void deleteThen404() throws Exception {
        long id = create("100", "Zomato", FOOD, "2026-11-14");

        mvc.perform(delete("/api/v1/expenses/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/expenses/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Expense " + id + " not found"));
    }

    @Test
    void listFiltersByMonthNewestFirst() throws Exception {
        create("100", "Old", FOOD, "2026-10-31");
        create("200", "First", FOOD, "2026-11-01");
        create("300", "Last", FOOD, "2026-11-30");

        mvc.perform(get("/api/v1/expenses").param("month", "2026-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].merchant").value("Last"))
                .andExpect(jsonPath("$.content[1].merchant").value("First"));
    }

    @Test
    void summaryTotalsByCategoryBiggestFirst() throws Exception {
        create("450.50", "Zomato", FOOD, "2026-11-14");
        create("99.49", "Swiggy", FOOD, "2026-11-20");
        create("1200", "Uber", TRANSPORT, "2026-11-21");
        create("999", "Next month", TRANSPORT, "2026-12-01");   // must not count

        mvc.perform(get("/api/v1/expenses/summary").param("month", "2026-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1749.99))
                .andExpect(jsonPath("$.count").value(3))
                .andExpect(jsonPath("$.byCategory", hasSize(2)))
                .andExpect(jsonPath("$.byCategory[0].categoryName").value("Transport"))
                .andExpect(jsonPath("$.byCategory[1].total").value(549.99));
    }

    @Test
    void badMonthReturns400() throws Exception {
        mvc.perform(get("/api/v1/expenses/summary").param("month", "november"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void categoriesListsTheTenDefaults() throws Exception {
        mvc.perform(get("/api/v1/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)));
    }

    private long create(String amount, String merchant, long categoryId, String spentOn) throws Exception {
        String json = mvc.perform(post("/api/v1/expenses").contentType(MediaType.APPLICATION_JSON)
                        .content(body(amount, merchant, categoryId, spentOn)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private static String body(String amount, String merchant, long categoryId, String spentOn) {
        return """
                {"amount": %s, "merchant": "%s", "categoryId": %d, "spentOn": "%s"}
                """.formatted(amount, merchant, categoryId, spentOn);
    }
}
