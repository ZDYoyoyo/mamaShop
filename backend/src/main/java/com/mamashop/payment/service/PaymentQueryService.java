package com.mamashop.payment.service;

import com.mamashop.common.ecpay.EcpayCheckMacValue;
import com.mamashop.common.logging.LogValues;
import com.mamashop.payment.config.EcpayProperties;
import com.mamashop.payment.repository.PaymentRepository;
import com.mamashop.payment.repository.PendingAttempt;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

/**
 * 付款結果不明時，向綠界查詢（QueryTradeInfo）。逾時自動取消前呼叫，見 OrderPaymentTimeoutListener。
 *
 * <h2>為什麼要查</h2>
 * 付款結果只靠綠界的通知（ReturnURL）。主機停機、網路斷掉，綠界重送幾次（當天四次）都沒成功的話，
 * 通知就永遠不會來：顧客已經扣款，訂單卻在 30 分鐘後被自動取消，而且沒有任何紀錄。
 * 所以「沒收到通知」只代表「不知道」，取消前要先問綠界。
 *
 * <h2>判斷規則（綠界查詢的 TradeStatus，2026-12-29 用測試環境實際確認）</h2>
 * <ul>
 *   <li>{@code 1} 已付款 → 和收到通知一樣，訂單改成備貨中</li>
 *   <li>{@code 10200095} 消費者沒完成付款、{@code 10200047} 查無此交易（顧客按了「前往付款」但沒有真的到綠界）→ 沒付款</li>
 *   <li>{@code 0} 已建立、還沒付款：綠界文件說信用卡可能「銀行尚未回覆」，建議付款 40 分鐘後再查。
 *       付款嘗試建立不到 40 分鐘 → 不確定，稍後再查；超過 → 沒付款</li>
 *   <li>其他代碼、連線失敗、逾時、HTTP 403（呼叫太快，要等 30 分鐘）、檢查碼不符 → 不確定</li>
 * </ul>
 *
 * <h2>為什麼這個方法沒有 @Transactional</h2>
 * 呼叫外部 API 可能要好幾秒，不能放在鎖住訂單的交易裡（會擋住同一張訂單的付款通知、顧客操作）。
 * 所以先查（不鎖），查到已付款才開交易、鎖訂單、依最新狀態處理（{@link PaymentService#confirmPaidByQuery}）。
 * 取消也一樣在之後的另一個交易裡鎖住訂單、重新檢查狀態，查詢後才進來的通知不會被覆蓋。
 */
@Service
public class PaymentQueryService {

    private static final Logger log = LoggerFactory.getLogger(PaymentQueryService.class);

    static final String PAID = "1";
    static final String NOT_PAID_YET = "0";
    static final String PAYMENT_NOT_COMPLETED = "10200095";
    static final String TRADE_NOT_FOUND = "10200047";
    /** 綠界文件：信用卡「付款後40分鐘後再呼叫API查詢付款結果」 */
    static final Duration SETTLE_TIME = Duration.ofMinutes(40);

    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final EcpayPaymentGateway gateway;
    private final EcpayProperties ecpay;
    private final Clock clock;

    @Autowired
    public PaymentQueryService(PaymentRepository paymentRepository, PaymentService paymentService,
                               EcpayPaymentGateway gateway, EcpayProperties ecpay) {
        this(paymentRepository, paymentService, gateway, ecpay, Clock.systemUTC());
    }

    PaymentQueryService(PaymentRepository paymentRepository, PaymentService paymentService,
                        EcpayPaymentGateway gateway, EcpayProperties ecpay, Clock clock) {
        this.paymentRepository = paymentRepository;
        this.paymentService = paymentService;
        this.gateway = gateway;
        this.ecpay = ecpay;
        this.clock = clock;
    }

    /**
     * 查詢這張訂單所有還在等結果的付款嘗試。訂單已經不是「待付款」，或從來沒開過付款頁，就不用查（NOT_PAID，
     * 之後的取消會再依最新狀態判斷）。
     */
    public PaymentCheck checkPendingAttempts(String orderNo) {
        List<PendingAttempt> attempts = paymentRepository.findPendingAttempts(orderNo);
        if (attempts.isEmpty()) {
            return PaymentCheck.NOT_PAID;
        }
        if (!ecpay.enabled()) {
            log.error("訂單 {} 有付款結果不明的交易，但線上付款已關閉、無法向綠界查詢", orderNo);
            return PaymentCheck.UNKNOWN;
        }
        boolean unknown = false;
        for (PendingAttempt attempt : attempts) {
            switch (check(attempt)) {
                case PAID -> {
                    return PaymentCheck.PAID;
                }
                case UNKNOWN -> unknown = true;
                case NOT_PAID -> { }
            }
        }
        return unknown ? PaymentCheck.UNKNOWN : PaymentCheck.NOT_PAID;
    }

    private PaymentCheck check(PendingAttempt attempt) {
        String merchantTradeNo = attempt.merchantTradeNo();
        Map<String, String> result;
        try {
            result = query(merchantTradeNo);
        } catch (RestClientException e) {
            log.warn("向綠界查詢交易 {} 失敗：{}", merchantTradeNo, e.toString());
            return PaymentCheck.UNKNOWN;
        }
        if (!EcpayCheckMacValue.verify(result, ecpay.hashKey(), ecpay.hashIv())
                || !ecpay.merchantId().equals(result.get("MerchantID"))
                || !merchantTradeNo.equals(result.get("MerchantTradeNo"))) {
            log.warn("向綠界查詢交易 {} 的回應不可信（檢查碼或交易編號不符），忽略", merchantTradeNo);
            return PaymentCheck.UNKNOWN;
        }
        String status = result.get("TradeStatus");
        return switch (status) {
            case PAID -> {
                // confirmPaidByQuery 回 false：已經處理過（通知剛好同時進來）或金額不符（已記 ERROR）
                // 兩種都不能取消：前者訂單已經不是待付款，後者要人工確認
                boolean recorded = paymentService.confirmPaidByQuery(merchantTradeNo, result.get("TradeNo"),
                        result.get("PaymentType"), result.get("TradeAmt"));
                log.info("向綠界查詢交易 {}：已付款{}", merchantTradeNo, recorded ? "，已補上付款紀錄" : "");
                yield PaymentCheck.PAID;
            }
            case PAYMENT_NOT_COMPLETED, TRADE_NOT_FOUND -> PaymentCheck.NOT_PAID;
            case NOT_PAID_YET -> clock.instant().isBefore(attempt.createdAt().plus(SETTLE_TIME))
                    ? PaymentCheck.UNKNOWN : PaymentCheck.NOT_PAID;
            case null, default -> {
                log.warn("向綠界查詢交易 {}：無法判斷的狀態 {}", merchantTradeNo, LogValues.safe(status));
                yield PaymentCheck.UNKNOWN;
            }
        };
    }

    private Map<String, String> query(String merchantTradeNo) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("MerchantID", ecpay.merchantId());
        fields.put("MerchantTradeNo", merchantTradeNo);
        // 綠界只接受 3 分鐘內的時間（Unix 秒數）
        fields.put("TimeStamp", String.valueOf(Instant.now(clock).getEpochSecond()));
        fields.put(EcpayCheckMacValue.FIELD, EcpayCheckMacValue.compute(fields, ecpay.hashKey(), ecpay.hashIv()));
        return parse(gateway.post(EcpayPaymentGateway.QUERY_TRADE_PATH, fields));
    }

    /**
     * 回應是 key=value&key=value，但<b>值沒有 URL 編碼</b>（測試環境實際看到：商品名稱的中文、空白、% 都原樣回傳，
     * & 和 = 會被綠界拿掉）。所以只用 & 和第一個 = 切開，不做 URL decode，檢查碼也是用原樣的值算才對得上
     */
    static Map<String, String> parse(String body) {
        Map<String, String> result = new LinkedHashMap<>();
        if (body == null) {
            return result;
        }
        for (String pair : body.trim().split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                result.put(pair.substring(0, eq), pair.substring(eq + 1));
            }
        }
        return result;
    }
}
