package com.mamashop.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mamashop.shop.config.ShopProperties;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** LINE 連結會做成按鈕給顧客點：只接受 LINE 官方網域，設錯就啟動失敗 */
class ShopPropertiesTest {

    @ParameterizedTest
    @ValueSource(strings = {"https://lin.ee/AbCdEfG", "https://line.me/R/ti/p/@123abcde", "https://page.line.me/123abcde", ""})
    void acceptsLineLinks_orEmpty(String url) {
        assertThat(properties(url).lineUrl()).isEqualTo(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://lin.ee/AbCdEfG",          // 不是 https
            "https://lin.ee.evil.example/x",   // 看起來像但不是 LINE 的網域
            "https://evil.example/lin.ee/x",
            "javascript:alert(1)",
            "https://lin.ee/x\"><script>"})
    void rejectsOtherLinks(String url) {
        assertThatThrownBy(() -> properties(url))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SHOP_LINE_URL");
    }

    private static ShopProperties properties(String lineUrl) {
        return new ShopProperties("王大明", "a@example.com", "0900000000", "高雄市", "", lineUrl);
    }
}
