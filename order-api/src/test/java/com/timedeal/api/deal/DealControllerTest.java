package com.timedeal.api.deal;

import com.jayway.jsonpath.JsonPath;
import com.timedeal.api.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DealControllerTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void 타임딜_생성후_조회() throws Exception {
        String body = """
                {
                  "name": "한정판",
                  "price": 10000,
                  "totalQuantity": 100,
                  "startAt": "2026-12-01T00:00:00Z"
                }
                """;

        String response = mockMvc.perform(post("/deals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andReturn().getResponse().getContentAsString();

        long id = ((Number) JsonPath.read(response, "$.id")).longValue();

        mockMvc.perform(get("/deals/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value("한정판"))
                .andExpect(jsonPath("$.price").value(10000))
                .andExpect(jsonPath("$.totalQuantity").value(100))
                .andExpect(jsonPath("$.remainingQuantity").value(100))
                .andExpect(jsonPath("$.startAt").value("2026-12-01T00:00:00Z"));
    }

    @Test
    void 없는_타임딜_조회시_404() throws Exception {
        mockMvc.perform(get("/deals/{id}", 999999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("DEAL_NOT_FOUND"))
                .andExpect(jsonPath("$.message").isString());
    }
}
