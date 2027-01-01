package com.mamashop.traffic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mamashop.traffic.dto.SourceCount;
import com.mamashop.traffic.dto.TrafficResponse;
import com.mamashop.traffic.service.TrafficService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

/** 來源統計：前台記錄（不用登入）、後台查詢（限管理員）、同時記錄不會少算。真的資料庫 */
@SpringBootTest
@AutoConfigureMockMvc
class TrafficIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private TrafficService trafficService;
    @Autowired private JdbcTemplate jdbc;

    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Taipei"));

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM visit_sources");
    }

    @Test
    void recordVisit_withoutLogin_andAdminSeesSummary() throws Exception {
        visit("{\"from\":\"threads\"}");
        visit("{\"from\":\"threads\"}");
        visit("{\"referrer\":\"https://l.instagram.com/\"}");
        visit("{\"from\":\"ig\"}");
        visit("{}");

        TrafficResponse summary = trafficService.summary(7);
        assertThat(summary.total()).isEqualTo(5);
        assertThat(summary.sources()).containsExactly(
                new SourceCount("instagram", 2), new SourceCount("threads", 2), new SourceCount("direct", 1));
        assertThat(summary.daily()).hasSize(7);
        assertThat(summary.daily().getFirst().date()).isEqualTo(today);
        assertThat(summary.daily().getFirst().visits()).isEqualTo(5);
        assertThat(summary.daily().get(1).visits()).isZero();
        assertThat(summary.from()).isEqualTo(today.minusDays(6));
    }

    @Test
    void invalidRequest_isRejected() throws Exception {
        mockMvc.perform(post("/api/visits").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"referrer\":\"" + "a".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM visit_sources", Long.class)).isZero();
    }

    /** 有人亂送大量不同的標記：一天最多 30 種，其他算 other，資料表不會無限長大 */
    @Test
    void manyDifferentTags_areCappedPerDay() {
        for (int i = 0; i < 50; i++) {
            trafficService.record("spam" + i, null, "happydaling.com");
        }
        trafficService.record("threads", null, "happydaling.com"); // 常見的來源不受限制

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM visit_sources", Long.class)).isLessThanOrEqualTo(32);
        assertThat(jdbc.queryForObject("SELECT visits FROM visit_sources WHERE source = 'other'", Integer.class))
                .isEqualTo(20);
        assertThat(jdbc.queryForObject("SELECT visits FROM visit_sources WHERE source = 'threads'", Integer.class))
                .isEqualTo(1);
    }

    /** 20 個訪客同時進來：upsert 在資料庫裡排隊，不會少算、也不會違反 UNIQUE */
    @Test
    void concurrentVisits_areAllCounted() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(20);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    trafficService.record("threads", null, "happydaling.com");
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            pool.shutdown();
        }
        assertThat(jdbc.queryForObject("SELECT visits FROM visit_sources WHERE source = 'threads'", Integer.class))
                .isEqualTo(20);
    }

    @Test
    void summary_requiresAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/traffic")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void summary_forAdmin_andDaysIsLimited() throws Exception {
        visit("{\"from\":\"threads\"}");
        mockMvc.perform(get("/api/admin/traffic").param("days", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.sources[0].source").value("threads"))
                .andExpect(jsonPath("$.data.daily.length()").value(7));
        mockMvc.perform(get("/api/admin/traffic").param("days", "0")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/traffic").param("days", "367")).andExpect(status().isBadRequest());
    }

    private void visit(String body) throws Exception {
        mockMvc.perform(post("/api/visits").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent());
    }
}
