package com.mamashop.payment.service;

import com.mamashop.payment.config.EcpayProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * 呼叫綠界金流 API 的 HTTP 那一層：送 form、拿回純文字（和物流的 EcpayLogisticsGateway 同樣的做法）。
 *
 * <p>獨立成一個類別，測試時可以換成假的（@MockitoBean）；簽章、解析、判斷都在 {@link PaymentQueryService}。
 * 網址用付款頁（ECPAY_CASHIER_URL）的主機：測試環境 payment-stage、正式環境 payment，不用另外設定。
 * 逾時一定要設（預設無限等待），查詢是在背景的 RabbitMQ 消費者執行緒，卡住會擋住後面的訊息。
 */
@Component
public class EcpayPaymentGateway {

    static final String QUERY_TRADE_PATH = "/Cashier/QueryTradeInfo/V5";

    private final RestClient restClient;

    public EcpayPaymentGateway(EcpayProperties properties) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(15));
        this.restClient = RestClient.builder().baseUrl(origin(properties.cashierUrl()))
                .requestFactory(requestFactory)
                .build();
    }

    /** POST form（UTF-8）到綠界，回傳回應內容。HTTP 不是 2xx（例如呼叫太快的 403）會丟 RestClientException */
    public String post(String path, Map<String, String> fields) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        fields.forEach(form::add);
        byte[] body = restClient.post()
                .uri(path)
                .contentType(new MediaType(MediaType.APPLICATION_FORM_URLENCODED, StandardCharsets.UTF_8))
                .body(form)
                .retrieve()
                .body(byte[].class);
        return body == null ? "" : new String(body, StandardCharsets.UTF_8);
    }

    /** https://payment.ecpay.com.tw/Cashier/AioCheckOut/V5 → https://payment.ecpay.com.tw */
    static String origin(String cashierUrl) {
        if (cashierUrl == null || cashierUrl.isBlank()) {
            return "";
        }
        URI uri = URI.create(cashierUrl);
        return uri.getScheme() + "://" + uri.getRawAuthority();
    }
}
