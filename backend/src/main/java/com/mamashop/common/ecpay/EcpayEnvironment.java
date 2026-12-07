package com.mamashop.common.ecpay;

import java.net.URI;
import java.util.Set;

/**
 * 啟動時檢查綠界設定（金流 EcpayProperties、物流 EcpayLogisticsProperties 共用）。
 *
 * <p>擋兩種設錯的情況，設錯就讓後端啟動失敗，不要等顧客付款才發現：
 * <ol>
 *   <li><b>網址不是綠界的</b>：只接受 https 而且主機在 ecpay.com.tw 底下。打錯字（或被改成別的網址）時，
 *       顧客會被導到別的網站付款、物流單會送到別的地方</li>
 *   <li><b>正式網址＋公開的測試商店</b>：綠界的測試商店代號與 HashKey 公開在官方文件上，任何人都知道。
 *       正式環境如果還用它們，任何人都能自己算出檢查碼，偽造「付款成功」「已取件」的通知</li>
 * </ol>
 * 反過來「測試網址＋正式金鑰」不擋：綠界的測試環境不認正式商店，第一次付款就會失敗，不會造成損失。
 */
public final class EcpayEnvironment {

    /** 綠界正式環境的主機（金流付款頁、物流） */
    private static final Set<String> PRODUCTION_HOSTS = Set.of("payment.ecpay.com.tw", "logistics.ecpay.com.tw");

    /** 綠界官方文件公開的測試商店代號（金流 3002607、2000132、3002599、2000214；物流 C2C 2000933、B2C 2000132） */
    private static final Set<String> PUBLIC_TEST_MERCHANT_IDS = Set.of("3002607", "2000132", "3002599", "2000214", "2000933");

    /** 上面測試商店對應的公開 HashKey（只比對 HashKey 就夠，HashIV 一起公開的） */
    private static final Set<String> PUBLIC_TEST_HASH_KEYS = Set.of("pwFHCqoQZGmho4w6", "5294y06JbISpM5x9", "XBERn1YOvpM9nfZc");

    private EcpayEnvironment() {
    }

    /**
     * @param envPrefix 錯誤訊息裡的環境變數名稱，例如 ECPAY 或 ECPAY_LOGISTICS
     * @param urlEnv    網址的環境變數名稱，例如 ECPAY_CASHIER_URL
     */
    public static void check(String envPrefix, String urlEnv, String url, String merchantId, String hashKey) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(urlEnv + " 不是正確的網址：" + url);
        }
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || host == null
                || !(host.equals("ecpay.com.tw") || host.endsWith(".ecpay.com.tw"))) {
            throw new IllegalStateException(urlEnv + " 必須是 https://….ecpay.com.tw 的綠界網址，目前是：" + url);
        }
        if (PRODUCTION_HOSTS.contains(host)
                && (PUBLIC_TEST_MERCHANT_IDS.contains(merchantId) || PUBLIC_TEST_HASH_KEYS.contains(hashKey))) {
            throw new IllegalStateException(urlEnv + " 是綠界正式環境，但 " + envPrefix + "_MERCHANT_ID／"
                    + envPrefix + "_HASH_KEY 還是綠界公開的測試商店：任何人都能偽造通知。"
                    + "請換成自己申請的正式商店代號與金鑰，或把網址改回測試環境（-stage）");
        }
    }
}
