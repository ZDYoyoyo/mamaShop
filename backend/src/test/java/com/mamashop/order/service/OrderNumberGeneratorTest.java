package com.mamashop.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OrderNumberGeneratorTest {

    @Test
    void usesTaiwanDate() {
        // UTC 2026-11-11 17:00 = 台灣 2026-11-12 01:00 → 日期要是 261112
        Clock utc = Clock.fixed(Instant.parse("2026-11-11T17:00:00Z"), ZoneOffset.UTC);

        String orderNo = new OrderNumberGenerator(utc).generate();

        assertThat(orderNo).matches("M261112\\d{10}");
    }

    /**
     * 隨機數字真的是隨機的：產生 10,000 個，幾乎不會重複。
     *
     * <p>不能要求「完全不重複」：10 位數有 100 億種，但抽 10,000 次剛好抽到兩個一樣的機率約 0.5%
     * （生日問題：n² / 2N = 10⁸ / 2×10¹⁰），CI 實際遇過（2027-01-01，9,999 個不重複）。
     * 重複超過 5 個的機率小到可以忽略（遠小於十億分之一）；亂數壞掉（例如每次都一樣、只有少數幾種）時會差非常多。
     * 正式環境真的撞號時，資料庫的 UNIQUE 會擋下、交易回滾，見 OrderNumberGenerator 的說明
     */
    @Test
    void numbersAreAlmostNeverRepeated() {
        OrderNumberGenerator generator = new OrderNumberGenerator();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            seen.add(generator.generate());
        }
        assertThat(seen).hasSizeGreaterThanOrEqualTo(9_995);
    }
}
