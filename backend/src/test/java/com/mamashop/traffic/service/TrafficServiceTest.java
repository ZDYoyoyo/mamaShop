package com.mamashop.traffic.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 判斷來源：連結標記優先，其次是來源網站，都沒有就是直接 */
class TrafficServiceTest {

    private static final String OWN = "happydaling.com";

    @ParameterizedTest(name = "from={0}, referrer={1} → {2}")
    @CsvSource(nullValues = "null", value = {
            // 連結標記優先（轉小寫），簡寫換成和來源網站一樣的名稱
            "threads, https://l.instagram.com/, threads",
            "IG, null, instagram",
            "igstory, null, igstory",
            "fb, null, facebook",
            // 標記格式不對就不用，改看來源網站
            "'<script>', https://www.facebook.com/, facebook",
            "'a b', null, direct",
            "'', null, direct",
            // 來源網站：子網域也認得
            "null, https://www.facebook.com/, facebook",
            "null, https://m.facebook.com/story.php?id=1, facebook",
            "null, https://l.facebook.com/, facebook",
            "null, https://l.instagram.com/, instagram",
            "null, https://www.threads.net/@shop, threads",
            "null, https://www.threads.com/, threads",
            "null, https://www.google.com.tw/, google",
            "null, https://www.google.com/, google",
            "null, https://line.me/R/, line",
            // 不認得的網站、壞掉的網址、自己的網站
            "null, https://notgoogle.com/, other",
            "null, https://evil-facebook.com/, other",
            "null, https://example.com/page, other",
            "null, 'not a url', direct",
            "null, https://happydaling.com/products/3, direct",
            "null, null, direct",
    })
    void classify(String from, String referrer, String expected) {
        assertThat(TrafficService.classify(from, referrer, OWN)).isEqualTo(expected);
    }

    @Test
    void tagLongerThanThirtyCharacters_isIgnored() {
        assertThat(TrafficService.classify("a".repeat(31), null, OWN)).isEqualTo("direct");
        assertThat(TrafficService.classify("a".repeat(30), null, OWN)).isEqualTo("a".repeat(30));
    }
}
