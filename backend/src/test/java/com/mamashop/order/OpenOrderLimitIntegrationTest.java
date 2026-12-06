package com.mamashop.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mamashop.category.repository.CategoryRepository;
import com.mamashop.common.exception.BusinessException;
import com.mamashop.common.exception.ErrorCode;
import com.mamashop.order.dto.CreateOrderRequest;
import com.mamashop.order.service.OrderService;
import com.mamashop.product.entity.Product;
import com.mamashop.product.entity.ProductStatus;
import com.mamashop.product.repository.ProductRepository;
import com.mamashop.shipping.entity.ShippingMethodCode;
import com.mamashop.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 每位顧客的未處理訂單上限（資安稽核）：下單就扣庫存、貨到付款訂單不會逾時取消，
 * 沒有上限的話一個帳號可以用很多筆貨到付款訂單把全部庫存佔住。
 *
 * <p>刻意不加 @Transactional：每次下單都要真的 COMMIT，下一筆才數得到（原因見 OrderTestData）。
 */
@SpringBootTest(properties = "app.order.max-open-orders=3")
class OpenOrderLimitIntegrationTest {

    @Autowired private OrderService orderService;
    @Autowired private UserRepository userRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private JdbcTemplate jdbc;

    private OrderTestData data;

    @BeforeEach
    void setUp() {
        data = new OrderTestData(userRepository, categoryRepository, productRepository, jdbc);
        data.setUp();
    }

    @AfterEach
    void cleanUp() {
        data.cleanUp();
    }

    @Test
    void fourthOpenOrder_isRejected_andDoesNotDeductStock() {
        Product product = data.product("限購測試包", "500.00", 100, ProductStatus.ON_SALE);
        Long userId = data.user().getId();

        for (int i = 0; i < 3; i++) {
            orderService.createOrder(userId, request(product.getId()));
        }

        assertThatThrownBy(() -> orderService.createOrder(userId, request(product.getId())))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_OPEN_ORDERS);
        assertThat(data.stockOf(product)).isEqualTo(97);
        assertThat(data.orderCount()).isEqualTo(3);
    }

    @Test
    void afterCancellingOne_canOrderAgain() {
        Product product = data.product("限購測試包", "500.00", 100, ProductStatus.ON_SALE);
        Long userId = data.user().getId();

        String first = orderService.createOrder(userId, request(product.getId())).orderNo();
        orderService.createOrder(userId, request(product.getId()));
        orderService.createOrder(userId, request(product.getId()));
        orderService.cancelMyOrder(userId, first);

        orderService.createOrder(userId, request(product.getId()));

        assertThat(data.orderCount()).isEqualTo(4);
    }

    @Test
    void limitIsPerCustomer() {
        Product product = data.product("限購測試包", "500.00", 100, ProductStatus.ON_SALE);
        for (int i = 0; i < 3; i++) {
            orderService.createOrder(data.user().getId(), request(product.getId()));
        }

        // 另一位顧客不受影響（orderCount 只數 data.user() 的訂單，所以用庫存確認第 4 筆有成立）
        orderService.createOrder(data.otherUser().getId(), request(product.getId()));

        assertThat(data.stockOf(product)).isEqualTo(96);
    }

    /**
     * 同一個人同時送出 10 筆：只能成功 3 筆。
     * 沒有鎖會員的話，10 筆可能都數到「0 筆未處理」而全部通過。
     */
    @Test
    void concurrentOrdersBySameCustomer_onlyLimitSucceed() throws Exception {
        Product product = data.product("限購測試包", "500.00", 100, ProductStatus.ON_SALE);
        Long userId = data.user().getId();
        int threads = 10;

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        int succeeded = 0;
        int rejected = 0;
        List<Throwable> unexpected = new ArrayList<>();
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return orderService.createOrder(userId, request(product.getId()));
                }));
            }
            ready.await();
            start.countDown();
            for (Future<?> future : futures) {
                try {
                    future.get(60, TimeUnit.SECONDS);
                    succeeded++;
                } catch (ExecutionException e) {
                    if (e.getCause() instanceof BusinessException be
                            && be.getErrorCode() == ErrorCode.TOO_MANY_OPEN_ORDERS) {
                        rejected++;
                    } else {
                        unexpected.add(e.getCause());
                    }
                }
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(unexpected).isEmpty();
        assertThat(succeeded).isEqualTo(3);
        assertThat(rejected).isEqualTo(7);
        assertThat(data.stockOf(product)).isEqualTo(97);
    }

    private static CreateOrderRequest request(Long productId) {
        return new CreateOrderRequest(List.of(new CreateOrderRequest.Item(productId, 1)), ShippingMethodCode.HOME_DELIVERY,
                "王小明", "0912345678", "台北市", null, null, null, null);
    }
}
