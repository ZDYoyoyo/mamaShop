package com.mamashop.logistics.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 黑貓宅配的距離（影響運費）：只看地址開頭的縣市，綠界會再依地址修正 */
class ShipmentDistanceTest {

    private static final String SENDER = "高雄市林園區林園北路100號";

    @Test
    void sameCounty_isLocal() {
        assertThat(ShipmentService.distance(SENDER, "高雄市前鎮區中山二路2號")).isEqualTo("00");
    }

    @Test
    void otherCounty_isOutOfCounty_evenWithTaiVariant() {
        assertThat(ShipmentService.distance(SENDER, "台北市中正區重慶南路一段122號")).isEqualTo("01");
        assertThat(ShipmentService.distance("臺北市大安區1號", "台北市中正區重慶南路一段122號")).isEqualTo("00");
    }

    @Test
    void outlyingIslands() {
        assertThat(ShipmentService.distance(SENDER, "澎湖縣馬公市中正路1號")).isEqualTo("02");
        assertThat(ShipmentService.distance(SENDER, "金門縣金城鎮民生路1號")).isEqualTo("02");
        assertThat(ShipmentService.distance(SENDER, "連江縣南竿鄉介壽村1號")).isEqualTo("02");
    }
}
