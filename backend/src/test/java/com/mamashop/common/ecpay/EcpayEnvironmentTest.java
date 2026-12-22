package com.mamashop.common.ecpay;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mamashop.logistics.config.EcpayLogisticsProperties;
import com.mamashop.payment.config.EcpayProperties;
import org.junit.jupiter.api.Test;

/** 啟動時擋下設錯的綠界設定（上線前強化） */
class EcpayEnvironmentTest {

    private static final String STAGE_CASHIER = "https://payment-stage.ecpay.com.tw/Cashier/AioCheckOut/V5";
    private static final String PROD_CASHIER = "https://payment.ecpay.com.tw/Cashier/AioCheckOut/V5";
    private static final String SITE = "https://shop.example.com";

    @Test
    void stageUrl_withPublicTestStore_isAllowed() {
        // 測試站現在就是這樣設定的
        assertThatCode(() -> payment(STAGE_CASHIER, "3002607", "pwFHCqoQZGmho4w6")).doesNotThrowAnyException();
        assertThatCode(() -> logistics("https://logistics-stage.ecpay.com.tw", "2000933", "XBERn1YOvpM9nfZc"))
                .doesNotThrowAnyException();
    }

    @Test
    void productionUrl_withOwnStore_isAllowed() {
        assertThatCode(() -> payment(PROD_CASHIER, "3456789", "realKey123456789")).doesNotThrowAnyException();
        assertThatCode(() -> logistics("https://logistics.ecpay.com.tw", "3456789", "realKey123456789"))
                .doesNotThrowAnyException();
    }

    @Test
    void productionUrl_withPublicTestMerchantId_failsAtStartup() {
        assertThatThrownBy(() -> payment(PROD_CASHIER, "3002607", "realKey123456789"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("公開的測試商店");
        assertThatThrownBy(() -> logistics("https://logistics.ecpay.com.tw/", "2000933", "realKey123456789"))
                .hasMessageContaining("ECPAY_LOGISTICS_MERCHANT_ID");
    }

    @Test
    void productionUrl_withPublicTestHashKey_failsAtStartup() {
        // 商店代號換了、金鑰忘了換
        assertThatThrownBy(() -> payment(PROD_CASHIER, "3456789", "pwFHCqoQZGmho4w6"))
                .hasMessageContaining("公開的測試商店");
    }

    @Test
    void nonEcpayUrl_failsAtStartup() {
        assertThatThrownBy(() -> payment("https://payment.ecpay.com.tw.evil.example/V5", "3456789", "k"))
                .hasMessageContaining("ECPAY_CASHIER_URL 必須是");
        assertThatThrownBy(() -> payment("http://payment-stage.ecpay.com.tw/V5", "3002607", "k"))
                .hasMessageContaining("https");
        assertThatThrownBy(() -> logistics("https://logistic-stage.ecpay.com.tw.example", "2000933", "k"))
                .hasMessageContaining("ECPAY_LOGISTICS_API_URL 必須是");
    }

    @Test
    void disabled_isNotChecked() {
        assertThatCode(() -> new EcpayProperties(false, "3002607", "pwFHCqoQZGmho4w6", "iv", PROD_CASHIER, SITE))
                .doesNotThrowAnyException();
    }

    private static EcpayProperties payment(String url, String merchantId, String hashKey) {
        return new EcpayProperties(true, merchantId, hashKey, "iv", url, SITE);
    }

    private static EcpayLogisticsProperties logistics(String url, String merchantId, String hashKey) {
        return new EcpayLogisticsProperties(true, merchantId, hashKey, "iv", true, url, SITE, null, null, null, null);
    }
}
