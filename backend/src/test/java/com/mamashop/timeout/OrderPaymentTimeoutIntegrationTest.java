package com.mamashop.timeout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mamashop.category.entity.Category;
import com.mamashop.category.repository.CategoryRepository;
import com.mamashop.common.ecpay.EcpayCheckMacValue;
import com.mamashop.order.dto.AdminOrderDetailResponse;
import com.mamashop.order.dto.CreateOrderRequest;
import com.mamashop.order.entity.OrderStatus;
import com.mamashop.order.entity.PaymentMethod;
import com.mamashop.order.service.AdminOrderService;
import com.mamashop.order.service.OrderService;
import com.mamashop.payment.service.EcpayPaymentGateway;
import com.mamashop.product.entity.Product;
import com.mamashop.product.entity.ProductStatus;
import com.mamashop.product.repository.ProductRepository;
import com.mamashop.shipping.entity.ShippingMethodCode;
import com.mamashop.timeout.config.OrderTimeoutConfig;
import com.mamashop.user.entity.Role;
import com.mamashop.user.entity.User;
import com.mamashop.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;

/**
 * 逾時未付款自動取消（P01，用 M02 的 TTL＋死信佇列）：線上付款下單 → 2 秒沒付款 → 取消並歸還庫存。
 * 付款期限從 30 分鐘縮成 2 秒，真的 RabbitMQ。開過付款頁的訂單取消前會向綠界查詢（查詢 API 換成假的）。
 */
@SpringBootTest(properties = {
        "app.payment.ecpay.enabled=true",
        "app.payment.ecpay.merchant-id=3002607",
        "app.payment.ecpay.hash-key=test",
        "app.payment.ecpay.hash-iv=test",
        "app.order-timeout.enabled=true",
        "app.order-timeout.payment-timeout=2s",
        "spring.rabbitmq.listener.simple.auto-startup=true"})
class OrderPaymentTimeoutIntegrationTest {

    @Autowired private OrderService orderService;
    @Autowired private AdminOrderService adminOrderService;
    @Autowired private AmqpAdmin amqpAdmin;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private EcpayPaymentGateway paymentGateway;

    private Category category;
    private Product product;
    private User customer;

    @BeforeEach
    void setUp() {
        amqpAdmin.purgeQueue(OrderTimeoutConfig.PAYMENT_TIMEOUT_WAIT_QUEUE, false);
        amqpAdmin.purgeQueue(OrderTimeoutConfig.PAYMENT_TIMEOUT_QUEUE, false);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        category = new Category();
        category.setName("付款逾時測試-" + suffix);
        category = categoryRepository.save(category);
        product = new Product();
        product.setCategory(category);
        product.setName("付款逾時測試包");
        product.setPrice(new BigDecimal("500.00"));
        product.setStock(5);
        product.setStatus(ProductStatus.ON_SALE);
        product = productRepository.save(product);
        customer = new User();
        customer.setEmail("pay-timeout-" + suffix + "@example.com");
        customer.setPasswordHash("not-used");
        customer.setName("付款逾時測試");
        customer.setRole(Role.USER);
        customer = userRepository.save(customer);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM payments WHERE order_id IN (SELECT id FROM orders WHERE user_id = ?)", customer.getId());
        jdbc.update("DELETE FROM order_status_histories WHERE order_id IN (SELECT id FROM orders WHERE user_id = ?)", customer.getId());
        jdbc.update("DELETE FROM order_items WHERE order_id IN (SELECT id FROM orders WHERE user_id = ?)", customer.getId());
        jdbc.update("DELETE FROM orders WHERE user_id = ?", customer.getId());
        jdbc.update("DELETE FROM products WHERE category_id = ?", category.getId());
        jdbc.update("DELETE FROM categories WHERE id = ?", category.getId());
        jdbc.update("DELETE FROM users WHERE id = ?", customer.getId());
    }

    @Test
    void unpaidOrder_isCancelledAfterTimeout_andStockRestored() {
        String orderNo = orderService.createOrder(customer.getId(), request(PaymentMethod.ONLINE)).orderNo();
        assertThat(stock()).isEqualTo(3);

        await().atMost(Duration.ofSeconds(10)).until(() -> status(orderNo) == OrderStatus.CANCELLED);

        assertThat(stock()).isEqualTo(5);
        AdminOrderDetailResponse.HistoryResponse last = adminOrderService.get(orderNo).histories().getLast();
        assertThat(last.operatorName()).isEqualTo("系統");
        assertThat(last.note()).contains("未付款，系統自動取消");
    }

    /** 開過付款頁、通知沒來，查詢查到已付款：不取消，訂單進入備貨 */
    @Test
    void paymentStartedAndNotificationLost_queryFindsPaid_orderIsNotCancelled() {
        String orderNo = orderService.createOrder(customer.getId(), request(PaymentMethod.ONLINE)).orderNo();
        String tradeNo = pendingPayment(orderNo);
        queryAnswers("1");

        await().atMost(Duration.ofSeconds(10)).until(() -> status(orderNo) == OrderStatus.PROCESSING);
        assertThat(stock()).isEqualTo(3);
        verify(paymentGateway).post(anyString(), argThat(fields -> tradeNo.equals(fields.get("MerchantTradeNo"))));
    }

    /** 查到確定沒付款：和以前一樣取消、歸還庫存 */
    @Test
    void paymentStartedButNotCompleted_isCancelled() {
        String orderNo = orderService.createOrder(customer.getId(), request(PaymentMethod.ONLINE)).orderNo();
        pendingPayment(orderNo);
        queryAnswers("10200095");

        await().atMost(Duration.ofSeconds(10)).until(() -> status(orderNo) == OrderStatus.CANCELLED);
        assertThat(stock()).isEqualTo(5);
    }

    /**
     * 綠界一直查不到（連不上）：不取消，每過一個付款期限再查一次，查滿 4 次就停（交給人工，記 ERROR）。
     * 付款期限 2 秒，所以大約 8 秒內查完
     */
    @Test
    void queryKeepsFailing_orderIsNeverCancelled_andChecksStopAfterFourTimes() {
        String orderNo = orderService.createOrder(customer.getId(), request(PaymentMethod.ONLINE)).orderNo();
        pendingPayment(orderNo);
        when(paymentGateway.post(anyString(), anyMap())).thenThrow(new ResourceAccessException("綠界連不上"));

        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> verify(paymentGateway, times(4)).post(anyString(), anyMap()));
        await().pollDelay(Duration.ofSeconds(4)).atMost(Duration.ofSeconds(6)).until(() -> true);

        verify(paymentGateway, times(4)).post(anyString(), anyMap());
        assertThat(status(orderNo)).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(stock()).isEqualTo(3);
    }

    @Test
    void cashOnDeliveryOrder_isNotScheduled() {
        String orderNo = orderService.createOrder(customer.getId(), request(PaymentMethod.COD)).orderNo();

        await().pollDelay(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(5)).until(() -> true);
        assertThat(status(orderNo)).isEqualTo(OrderStatus.PENDING_CONFIRM);
        assertThat(stock()).isEqualTo(3);
    }

    /**
     * 模擬「顧客按了前往付款」留下的付款紀錄。直接寫資料庫：付款期限只有 2 秒，
     * 呼叫 startPayment 會因為「期限快到了」被拒絕（見 PaymentService#paymentStartDeadline）
     */
    private String pendingPayment(String orderNo) {
        String tradeNo = orderNo + "01";
        jdbc.update("INSERT INTO payments (order_id, merchant_trade_no, amount, status) "
                + "SELECT id, ?, total_amount, 'PENDING' FROM orders WHERE order_no = ?", tradeNo, orderNo);
        return tradeNo;
    }

    /** 假的綠界查詢 API：回傳查詢的那筆交易與指定狀態，金額照付款紀錄，檢查碼用測試設定的 HashKey／HashIV 簽 */
    private void queryAnswers(String tradeStatus) {
        when(paymentGateway.post(anyString(), anyMap())).thenAnswer(call -> {
            String tradeNo = call.<Map<String, String>>getArgument(1).get("MerchantTradeNo");
            Map<String, String> response = new LinkedHashMap<>();
            response.put("MerchantID", "3002607");
            response.put("MerchantTradeNo", tradeNo);
            response.put("TradeStatus", tradeStatus);
            response.put("TradeAmt", jdbc.queryForObject(
                    "SELECT amount::int FROM payments WHERE merchant_trade_no = ?", String.class, tradeNo));
            response.put("TradeNo", "2512290000000001");
            response.put("PaymentType", "Credit_CreditCard");
            response.put(EcpayCheckMacValue.FIELD, EcpayCheckMacValue.compute(response, "test", "test"));
            return response.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue())
                    .collect(Collectors.joining("&"));
        });
    }

    private OrderStatus status(String orderNo) {
        return adminOrderService.get(orderNo).order().status();
    }

    private int stock() {
        return jdbc.queryForObject("SELECT stock FROM products WHERE id = ?", Integer.class, product.getId());
    }

    private CreateOrderRequest request(PaymentMethod paymentMethod) {
        return new CreateOrderRequest(List.of(new CreateOrderRequest.Item(product.getId(), 2)),
                ShippingMethodCode.HOME_DELIVERY, "王小明", "0912345678", "台北市測試路 1 號", null, null, null, null,
                paymentMethod);
    }
}
