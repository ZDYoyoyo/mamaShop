package com.mamashop.shop;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** 商店資訊（GET /api/shop-info）：經營者資料從設定讀取，不用登入 */
class ShopInfoIntegrationTest {

    @Nested
    @SpringBootTest(properties = {
            "app.shop.operator=王大明",
            "app.shop.contact-email= service@example.com ",
            "app.shop.phone=0900000000",
            "app.shop.address=高雄市",
            "app.shop.service-hours=週一至週五 10:00-18:00",
            "app.shop.line-url= https://lin.ee/AbCdEfG "
    })
    @AutoConfigureMockMvc
    class Configured {

        @Autowired private MockMvc mockMvc;

        @Test
        void returnsConfiguredValues_trimmed_andComplete() throws Exception {
            mockMvc.perform(get("/api/shop-info"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.name").value("達玲幸福手作"))
                    .andExpect(jsonPath("$.data.operator").value("王大明"))
                    .andExpect(jsonPath("$.data.contactEmail").value("service@example.com"))
                    .andExpect(jsonPath("$.data.phone").value("0900000000"))
                    .andExpect(jsonPath("$.data.address").value("高雄市"))
                    .andExpect(jsonPath("$.data.serviceHours").value("週一至週五 10:00-18:00"))
                    .andExpect(jsonPath("$.data.lineUrl").value("https://lin.ee/AbCdEfG"))
                    .andExpect(jsonPath("$.data.complete").value(true));
        }
    }

    @Nested
    @SpringBootTest(properties = {"app.shop.operator=", "app.shop.contact-email=", "app.shop.phone=", "app.shop.address="})
    @AutoConfigureMockMvc
    class NotConfigured {

        @Autowired private MockMvc mockMvc;

        @Test
        void returnsEmptyStrings_andNotComplete() throws Exception {
            mockMvc.perform(get("/api/shop-info"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.operator").value(""))
                    .andExpect(jsonPath("$.data.lineUrl").value(""))
                    .andExpect(jsonPath("$.data.complete").value(false));
        }
    }
}
