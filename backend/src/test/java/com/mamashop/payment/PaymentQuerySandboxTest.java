package com.mamashop.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mamashop.common.ecpay.EcpayCheckMacValue;
import com.mamashop.common.ecpay.EcpayCheckMacValueTest;
import com.mamashop.payment.config.EcpayProperties;
import com.mamashop.payment.repository.PaymentRepository;
import com.mamashop.payment.repository.PendingAttempt;
import com.mamashop.payment.service.EcpayPaymentGateway;
import com.mamashop.payment.service.PaymentCheck;
import com.mamashop.payment.service.PaymentQueryService;
import com.mamashop.payment.service.PaymentService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 真的連到綠界測試環境（公開測試商店 3002607）查詢交易：驗證送出的檢查碼、回應的解析與驗簽。
 * 會連外網，平常不跑：{@code ECPAY_SANDBOX_TEST=true ./mvnw test -Dtest=PaymentQuerySandboxTest}
 */
@EnabledIfEnvironmentVariable(named = "ECPAY_SANDBOX_TEST", matches = "true")
class PaymentQuerySandboxTest {

    private static final String CASHIER = "https://payment-stage.ecpay.com.tw/Cashier/AioCheckOut/V5";

    private final EcpayProperties properties = new EcpayProperties(true, "3002607", EcpayCheckMacValueTest.HASH_KEY,
            EcpayCheckMacValueTest.HASH_IV, CASHIER, "https://shop.example.com");
    private final EcpayPaymentGateway gateway = new EcpayPaymentGateway(properties);
    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final PaymentQueryService service = new PaymentQueryService(paymentRepository, mock(PaymentService.class),
            gateway, properties);

    /** 建立了交易（顧客打開付款頁）但還沒付款：剛建立的 → 不確定（不取消） */
    @Test
    void createdButUnpaidTrade_isUnknown() {
        String tradeNo = "MQ" + System.currentTimeMillis();
        createTrade(tradeNo);
        when(paymentRepository.findPendingAttempts("M1")).thenReturn(List.of(
                new PendingAttempt(tradeNo, new BigDecimal("850.00"), Instant.now())));

        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.UNKNOWN);
    }

    /** 綠界查無此交易（10200047，顧客按了前往付款但沒有真的到綠界）→ 沒付款 */
    @Test
    void unknownTrade_isNotPaid() {
        when(paymentRepository.findPendingAttempts("M1")).thenReturn(List.of(
                new PendingAttempt("MQNONE" + System.currentTimeMillis(), new BigDecimal("850.00"), Instant.now())));

        assertThat(service.checkPendingAttempts("M1")).isEqualTo(PaymentCheck.NOT_PAID);
    }

    /** 和 PaymentService#startPayment 一樣的欄位，直接 POST 到付款頁：綠界收到就會建立交易 */
    private void createTrade(String tradeNo) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("MerchantID", "3002607");
        fields.put("MerchantTradeNo", tradeNo);
        fields.put("MerchantTradeDate", DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss")
                .withZone(ZoneId.of("Asia/Taipei")).format(Instant.now()));
        fields.put("PaymentType", "aio");
        fields.put("TotalAmount", "850");
        fields.put("TradeDesc", "sandbox test");
        fields.put("ItemName", "手作布包 x 1#運費 x 1");
        fields.put("ReturnURL", "https://shop.example.com/api/payments/ecpay/notify");
        fields.put("ChoosePayment", "Credit");
        fields.put("EncryptType", "1");
        fields.put(EcpayCheckMacValue.FIELD, EcpayCheckMacValue.compute(fields, EcpayCheckMacValueTest.HASH_KEY,
                EcpayCheckMacValueTest.HASH_IV));
        assertThat(gateway.post("/Cashier/AioCheckOut/V5", fields)).doesNotContain("CheckMacValue Error");
    }
}
