package com.timedeal.api.order;

import com.timedeal.api.TestcontainersConfiguration;
import com.timedeal.api.deal.CreateDealRequest;
import com.timedeal.api.deal.DealService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.Instant;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OrderApiTest {

    static final Instant START_AT = Instant.parse("2026-12-01T00:00:00Z");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    DealService dealService;

    @MockitoBean
    Clock clock;

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(START_AT.plusSeconds(60));
    }

    @Test
    void 주문_접수시_202와_재고감소() throws Exception {
        long dealId = createDeal(100);

        order(dealId, "1")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.orderId").isString())
                .andExpect(jsonPath("$.status").value("PENDING"));

        mockMvc.perform(get("/deals/{id}", dealId))
                .andExpect(jsonPath("$.remainingQuantity").value(99));
    }

    @Test
    void 같은_사용자_두번째_주문은_409_ALREADY_PURCHASED() throws Exception {
        long dealId = createDeal(100);

        order(dealId, "1").andExpect(status().isAccepted());
        order(dealId, "1")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_PURCHASED"));
    }

    @Test
    void 재고0이면_409_SOLD_OUT() throws Exception {
        long dealId = createDeal(1);

        order(dealId, "1").andExpect(status().isAccepted());
        order(dealId, "2")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SOLD_OUT"));
    }

    @Test
    void 시작시각_정각은_허용() throws Exception {
        long dealId = createDeal(100);
        given(clock.instant()).willReturn(START_AT);

        order(dealId, "1").andExpect(status().isAccepted());
    }

    @Test
    void 시작시각_1ms전은_400_NOT_STARTED() throws Exception {
        long dealId = createDeal(100);
        given(clock.instant()).willReturn(START_AT.minusMillis(1));

        order(dealId, "1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_STARTED"));
    }

    @Test
    void 없는_딜_주문시_404_DEAL_NOT_FOUND() throws Exception {
        order(999999L, "1")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("DEAL_NOT_FOUND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "0", "-1"})
    void 잘못된_사용자ID는_400_INVALID_USER(String userId) throws Exception {
        long dealId = createDeal(100);

        order(dealId, userId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_USER"));
    }

    @Test
    void 사용자ID_헤더_누락시_400_INVALID_USER() throws Exception {
        long dealId = createDeal(100);

        mockMvc.perform(post("/deals/{dealId}/orders", dealId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_USER"));
    }

    @Test
    void 통계의_주문수는_확정된_주문만_센다() throws Exception {
        long dealId = createDeal(100);
        order(dealId, "1");
        order(dealId, "2");

        mockMvc.perform(get("/deals/{id}/stats", dealId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalQuantity").value(100))
                .andExpect(jsonPath("$.remainingQuantity").value(98))
                // 주문 수는 DB에 확정된 주문이다. 접수만 된 지금은 컨슈머가 확정하기 전이라 0이다.
                .andExpect(jsonPath("$.orderCount").value(0))
                .andExpect(jsonPath("$.duplicateUserCount").value(0));
    }

    private long createDeal(int quantity) {
        // DealService로 만들어야 Redis 재고 키까지 준비된다.
        return dealService.create(new CreateDealRequest("한정판", 10000, quantity, START_AT));
    }

    private ResultActions order(long dealId, String userId) throws Exception {
        return mockMvc.perform(post("/deals/{dealId}/orders", dealId).header("X-User-Id", userId));
    }
}
