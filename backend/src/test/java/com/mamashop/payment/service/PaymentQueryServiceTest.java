package com.mamashop.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mamashop.common.ecpay.EcpayCheckMacValue;
import com.mamashop.common.ecpay.EcpayCheckMacValueTest;
import com.mamashop.payment.config.EcpayProperties;
import com.mamashop.payment.repository.PaymentRepository;
import com.mamashop.payment.repository.PendingAttempt;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

/** 逾時取消前向綠界查詢付款結果：每種 TradeStatus 與查詢失敗的判斷 */
class PaymentQueryServiceTest {

    private static final String MERCHANT_ID = "3002607";
    private static final String KEY = EcpayCheckMacValueTest.HASH_KEY;
    private static final String IV = EcpayCheckMacValueTest.HASH_IV;
    private static final String TRADE = "M26122900000000101";
    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final PaymentService paymentService = mock(PaymentService.class);
    private final EcpayPaymentGateway gateway = mock(EcpayPaymentGateway.class);
    private PaymentQueryService service;

    @BeforeEach
    void setUp() {
        EcpayProperties properties = new EcpayProperties(true, MERCHANT_ID, KEY, IV,
                "https://payment-stage.ecpay.com.tw/Cashier/AioCheckOut/V5", "https://shop.example.com");
        service = new PaymentQueryService(paymentRepository, paymentService, gateway, properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void noPendingAttempt_isNotPaid_withoutCallingEcpay() {
        when(paymentRepository.findPendingAttempts("M1")).thenReturn(List.of());

        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.NOT_PAID);
        verifyNoInteractions(gateway);
    }

    @Test
    void paid_isRecordedLikeANotification() {
        pending(Duration.ofMinutes(30));
        respond(Map.of("TradeStatus", "1", "TradeNo", "2612291200000001", "PaymentType", "Credit_CreditCard",
                "TradeAmt", "850"));
        when(paymentService.confirmPaidByQuery(TRADE, "2612291200000001", "Credit_CreditCard", "850")).thenReturn(true);

        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.PAID);
        verify(paymentService).confirmPaidByQuery(TRADE, "2612291200000001", "Credit_CreditCard", "850");
    }

    @Test
    void sendsSignedQuery_withCurrentTimestamp() {
        pending(Duration.ofMinutes(30));
        respond(Map.of("TradeStatus", "10200095"));

        service.checkPendingAttempts("M1");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> fields = ArgumentCaptor.forClass(Map.class);
        verify(gateway).post(eq("/Cashier/QueryTradeInfo/V5"), fields.capture());
        assertThat(fields.getValue()).containsEntry("MerchantID", MERCHANT_ID).containsEntry("MerchantTradeNo", TRADE)
                .containsEntry("TimeStamp", String.valueOf(NOW.getEpochSecond()));
        assertThat(EcpayCheckMacValue.verify(fields.getValue(), KEY, IV)).isTrue();
    }

    @Test
    void notCompletedOrNotFound_isNotPaid() {
        pending(Duration.ofMinutes(30));
        respond(Map.of("TradeStatus", "10200095"));
        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.NOT_PAID);

        respond(Map.of("TradeStatus", "10200047"));
        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.NOT_PAID);
        verify(paymentService, never()).confirmPaidByQuery(anyString(), any(), any(), any());
    }

    /** 0（還沒付款）：綠界建議付款 40 分鐘後再查，之前可能只是銀行還沒回覆 */
    @Test
    void createdButUnpaid_isUnknownUntilFortyMinutes() {
        pending(Duration.ofMinutes(39));
        respond(Map.of("TradeStatus", "0"));
        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.UNKNOWN);

        pending(Duration.ofMinutes(40));
        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.NOT_PAID);
    }

    @Test
    void connectionFailureOr403OrUnknownCode_isUnknown() {
        pending(Duration.ofMinutes(30));
        doThrow(new ResourceAccessException("timeout")).when(gateway).post(anyString(), anyMap());
        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.UNKNOWN);

        doThrow(HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden", null, null, null))
                .when(gateway).post(anyString(), anyMap());
        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.UNKNOWN);

        respond(Map.of("TradeStatus", "10200084")); // 例如 TimeStamp 過期
        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.UNKNOWN);
    }

    /** 回應的檢查碼不對、或回的是別的商店／別筆交易：不相信，當作不確定（絕不能當成「沒付款」去取消） */
    @Test
    void untrustedResponse_isUnknown() {
        pending(Duration.ofMinutes(30));
        Map<String, String> response = response(Map.of("TradeStatus", "10200095"));
        response.put("TradeStatus", "1"); // 簽完才改
        doReturn(encode(response)).when(gateway).post(anyString(), anyMap());
        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.UNKNOWN);

        respond(Map.of("TradeStatus", "10200095", "MerchantTradeNo", "M99999999999999901"));
        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.UNKNOWN);

        respond(Map.of("TradeStatus", "10200095", "MerchantID", "2000132"));
        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.UNKNOWN);
        verify(paymentService, never()).confirmPaidByQuery(anyString(), any(), any(), any());
    }

    /** 同一張訂單開過兩次付款頁：一筆沒付、一筆不確定 → 不確定；有任何一筆已付款 → 已付款 */
    @Test
    void severalAttempts_paidWins_unknownBlocksCancel() {
        when(paymentRepository.findPendingAttempts("M1")).thenReturn(List.of(
                new PendingAttempt("M26122900000000101", new BigDecimal("850.00"), NOW.minus(Duration.ofHours(1))),
                new PendingAttempt("M26122900000000102", new BigDecimal("850.00"), NOW.minus(Duration.ofMinutes(20)))));
        when(gateway.post(anyString(), anyMap())).thenAnswer(call -> {
            String trade = call.<Map<String, String>>getArgument(1).get("MerchantTradeNo");
            String status = trade.endsWith("01") ? "10200095" : "0";
            return encode(response(Map.of("TradeStatus", status, "MerchantTradeNo", trade)));
        });

        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.UNKNOWN);
    }

    /**
     * 綠界測試環境實際的回應（2026-12-29，公開測試商店 3002607）：值沒有 URL 編碼，
     * 中文、空白、% 和 + 都原樣回來。用原樣的值驗證檢查碼才會通過
     */
    @Test
    void parsesRealStageResponse_andItsSignatureVerifies() {
        String body = "CustomField1=&CustomField2=&CustomField3=&CustomField4=&HandlingCharge=0"
                + "&ItemName=50%+折 (限量) x 1&MerchantID=3002607&MerchantTradeNo=MQ1798545731&PaymentDate="
                + "&PaymentType=&PaymentTypeChargeFee=0&StoreID=&TradeAmt=100&TradeDate=2026/12/29 20:02:12"
                + "&TradeNo=2612292002127399&TradeStatus=0"
                + "&CheckMacValue=52D4A3F03B69925D4258797A401226EDA25D02FEE68556B0ADA74F2A743EC9EC";
        Map<String, String> parsed = PaymentQueryService.parse(body);

        assertThat(parsed).containsEntry("ItemName", "50%+折 (限量) x 1").containsEntry("TradeStatus", "0")
                .containsEntry("TradeDate", "2026/12/29 20:02:12").containsEntry("CustomField1", "");
        assertThat(EcpayCheckMacValue.verify(parsed, KEY, IV)).isTrue();
    }

    private void pending(Duration age) {
        when(paymentRepository.findPendingAttempts("M1")).thenReturn(List.of(
                new PendingAttempt(TRADE, new BigDecimal("850.00"), NOW.minus(age))));
    }

    private void respond(Map<String, String> overrides) {
        doReturn(encode(response(overrides))).when(gateway).post(anyString(), anyMap());
    }

    /** 綠界查詢回應的欄位（欄位名稱照實際回應），簽好檢查碼 */
    private static Map<String, String> response(Map<String, String> overrides) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("CustomField1", "");
        fields.put("HandlingCharge", "0");
        fields.put("ItemName", "手作布包 x 1#運費 x 1");
        fields.put("MerchantID", MERCHANT_ID);
        fields.put("MerchantTradeNo", TRADE);
        fields.put("PaymentDate", "");
        fields.put("PaymentType", "");
        fields.put("PaymentTypeChargeFee", "0");
        fields.put("StoreID", "");
        fields.put("TradeAmt", "850");
        fields.put("TradeDate", "2026/12/29 19:30:00");
        fields.put("TradeNo", "2612291930000001");
        fields.put("TradeStatus", "0");
        fields.putAll(overrides);
        fields.put(EcpayCheckMacValue.FIELD, EcpayCheckMacValue.compute(fields, KEY, IV));
        return fields;
    }

    private static String encode(Map<String, String> fields) {
        return fields.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining("&"));
    }
}
