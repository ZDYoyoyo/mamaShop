package com.mamashop.order.service;

import com.mamashop.common.exception.BusinessException;
import com.mamashop.common.exception.ErrorCode;
import com.mamashop.common.exception.NotFoundException;
import com.mamashop.common.response.PageResponse;
import com.mamashop.order.dto.CreateOrderRequest;
import com.mamashop.order.dto.OrderDetailResponse;
import com.mamashop.order.dto.OrderSummaryResponse;
import com.mamashop.order.entity.Order;
import com.mamashop.order.entity.OrderItem;
import com.mamashop.order.entity.OrderStatus;
import com.mamashop.order.entity.OrderStatusHistory;
import com.mamashop.order.entity.PaymentMethod;
import com.mamashop.order.entity.PaymentStatus;
import com.mamashop.order.event.OrderAwaitingPaymentEvent;
import com.mamashop.order.event.OrderEvent;
import com.mamashop.order.event.OrderEventType;
import com.mamashop.order.repository.OrderRepository;
import com.mamashop.order.repository.OrderStatusHistoryRepository;
import com.mamashop.product.entity.Product;
import com.mamashop.product.repository.ProductRepository;
import com.mamashop.shipping.entity.ShippingMethod;
import com.mamashop.shipping.entity.ShippingMethodCode;
import com.mamashop.shipping.repository.ShippingMethodRepository;
import com.mamashop.user.entity.User;
import com.mamashop.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 訂單（顧客端）。
 *
 * <h2>建立訂單的流程（全部在同一個資料庫交易內）</h2>
 * <ol>
 *   <li>合併重複商品、依商品 id 排序</li>
 *   <li>確認付款方式可用（線上付款要有設定金流，P01）、運送方式可用，取得當下運費</li>
 *   <li><b>逐一條件更新扣庫存</b>：任何一個失敗就丟出例外 → 整筆交易回滾，前面扣掉的也會還原</li>
 *   <li>讀取商品（此時這些列已被本交易鎖住），把名稱、單價快照到訂單明細</li>
 *   <li>計算金額、產生訂單編號、寫入訂單與第一筆狀態紀錄</li>
 *   <li>發出事件（交易 commit 後才處理）：通知顧客（M01）；線上付款另外排定「逾時未付款自動取消」（P01）</li>
 * </ol>
 *
 * <h2>兩種付款方式的初始狀態</h2>
 * <ul>
 *   <li>貨到付款：「待確認」，等家人確認</li>
 *   <li>線上付款（P01）：「待付款」。<b>庫存在下單時就扣了</b>（不是付款時），所以沒付款的訂單要逾時自動取消把庫存還回去；
 *       付款本身在 payment 模組（PaymentService），這裡只負責建立訂單</li>
 * </ul>
 *
 * <h2>權限</h2>
 * 所有方法都帶 userId（來自 JWT），查詢條件一定包含 userId：顧客只能看到、取消自己的訂單。
 */
@Service
public class OrderService {

    /** 同一個商品合併後的最大數量（避免一次買光或惡意大量下單） */
    private static final int MAX_QUANTITY_PER_PRODUCT = 99;
    /** orders.total_amount 是 NUMERIC(10,2)，超過會在寫入時出錯，先擋下 */
    private static final BigDecimal MAX_ORDER_AMOUNT = new BigDecimal("99999999.99");
    /** 「未處理」的訂單：已經扣了庫存，但賣家還沒確認／顧客還沒付款 */
    private static final Set<OrderStatus> OPEN_STATUSES = EnumSet.of(OrderStatus.PENDING_PAYMENT, OrderStatus.PENDING_CONFIRM);
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ProductRepository productRepository;
    private final ShippingMethodRepository shippingMethodRepository;
    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final UserRepository userRepository;
    private final OrderNumberGenerator orderNumberGenerator;
    private final OrderStockService orderStockService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 線上付款有沒有開（P01，有設定綠界的商店資料才開）。
     * 用欄位注入而不是建構子：只是一個開關，單元測試（@InjectMocks）預設 false，需要時用 ReflectionTestUtils 打開
     */
    @Value("${app.payment.ecpay.enabled:false}")
    private boolean onlinePaymentEnabled;

    /**
     * 貨到付款有沒有開（主機的 COD_ENABLED，預設開）。
     * 初始值寫 true：單元測試（@InjectMocks）不會經過 Spring 注入，維持預設「開」，關閉的情況用 ReflectionTestUtils 設定
     */
    @Value("${app.payment.cod-enabled:true}")
    private boolean codEnabled = true;

    /**
     * 每位會員最多幾筆未處理訂單（0 = 不限制）。
     * 同樣用欄位注入：單元測試預設 0（不限制），需要時用 ReflectionTestUtils 設定
     */
    @Value("${app.order.max-open-orders:3}")
    private int maxOpenOrders;

    public OrderService(ProductRepository productRepository,
                        ShippingMethodRepository shippingMethodRepository,
                        OrderRepository orderRepository,
                        OrderStatusHistoryRepository historyRepository,
                        UserRepository userRepository,
                        OrderNumberGenerator orderNumberGenerator,
                        OrderStockService orderStockService,
                        ApplicationEventPublisher eventPublisher) {
        this.productRepository = productRepository;
        this.shippingMethodRepository = shippingMethodRepository;
        this.orderRepository = orderRepository;
        this.historyRepository = historyRepository;
        this.userRepository = userRepository;
        this.orderNumberGenerator = orderNumberGenerator;
        this.orderStockService = orderStockService;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 建立訂單。
     *
     * <p>@Transactional：這個方法裡所有 SQL 在同一個交易。方法正常結束 → COMMIT；
     * 丟出 RuntimeException（例如 BusinessException）→ ROLLBACK，扣掉的庫存、寫到一半的訂單全部還原。
     *
     * @param userId 下單的會員，一律從 JWT 取得（Controller 的 @AuthenticationPrincipal），不接受前端傳入
     */
    @Transactional
    public OrderDetailResponse createOrder(Long userId, CreateOrderRequest request) {
        // 1. 合併重複商品並依 id 排序（TreeMap 會自動排序，排序的原因見 OrderStockService.deduct）
        SortedMap<Long, Integer> quantities = mergeQuantities(request);

        // 2. 付款方式（P01）：線上付款要有設定金流才能用
        boolean online = request.paymentMethod() == PaymentMethod.ONLINE;
        if (online && !onlinePaymentEnabled) {
            throw new BusinessException(ErrorCode.PAYMENT_METHOD_UNAVAILABLE);
        }
        // 貨到付款關閉時也要在後端擋：前端隱藏選項只是方便顧客，有人可以直接呼叫 API
        if (!online && !codEnabled) {
            throw new BusinessException(ErrorCode.COD_UNAVAILABLE);
        }

        // 運送方式與運費（停用中的不能用）
        ShippingMethod shippingMethod = shippingMethodRepository.findByCode(request.shippingMethod())
                .filter(ShippingMethod::isEnabled)
                .orElseThrow(() -> new BusinessException(ErrorCode.SHIPPING_METHOD_UNAVAILABLE));

        // 未處理訂單上限：下單就扣庫存，貨到付款的訂單又不會逾時取消，
        // 不限制的話一個帳號可以一直下單把全部庫存佔住（資安稽核）
        checkOpenOrderLimit(userId);

        // 3. 扣庫存（任何一個失敗 → 例外 → 整筆回滾）
        orderStockService.deduct(quantities);

        // 4. 讀取商品做快照。扣庫存的 UPDATE 已經鎖住這些列，交易結束前別人改不了價格或狀態，
        //    所以這裡讀到的價格，就是和扣庫存同一個時間點的價格
        Map<Long, Product> products = productRepository.findAllById(quantities.keySet()).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));

        // 5. 建立訂單
        Order order = new Order();
        BigDecimal itemsAmount = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            Product product = products.get(entry.getKey());
            int quantity = entry.getValue();
            BigDecimal subtotal = product.getPrice().multiply(BigDecimal.valueOf(quantity));

            OrderItem item = new OrderItem();
            item.setProduct(product);
            item.setProductName(product.getName());   // 名稱快照：之後商品改名不影響這筆訂單
            item.setUnitPrice(product.getPrice());    // 價格快照：之後商品改價不影響這筆訂單
            item.setQuantity(quantity);
            item.setSubtotal(subtotal);
            order.addItem(item);

            itemsAmount = itemsAmount.add(subtotal);
        }

        BigDecimal shippingFee = shippingMethod.getFee(); // 運費快照
        BigDecimal totalAmount = itemsAmount.add(shippingFee);
        if (totalAmount.compareTo(MAX_ORDER_AMOUNT) > 0) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_TOO_LARGE);
        }
        // 綠界的金額只能是整數（新台幣元）
        if (online && totalAmount.stripTrailingZeros().scale() > 0) {
            throw new BusinessException(ErrorCode.ONLINE_PAYMENT_AMOUNT_INVALID);
        }

        // getReferenceById：只建立代理物件、不查詢資料庫（我們只需要 user_id 這個外鍵）
        User customer = userRepository.getReferenceById(userId);

        order.setOrderNo(orderNumberGenerator.generate());
        order.setUser(customer);
        order.setItemsAmount(itemsAmount);
        order.setShippingFee(shippingFee);
        order.setTotalAmount(totalAmount);
        order.setRecipientName(request.recipientName());
        order.setRecipientPhone(request.recipientPhone());
        order.setNote(request.note());
        applyShippingInfo(order, request);
        order.setPaymentMethod(request.paymentMethod());
        order.setPaymentStatus(PaymentStatus.UNPAID);
        // 貨到付款：先待家人確認；線上付款：先等付款（金流通知付款成功後才進入備貨，P01）
        OrderStatus initial = online ? OrderStatus.PENDING_PAYMENT : OrderStatus.PENDING_CONFIRM;
        order.setStatus(initial);
        orderRepository.save(order); // cascade 會一起 INSERT 所有明細

        historyRepository.save(new OrderStatusHistory(order, null, initial, customer,
                online ? "顧客下單（線上付款）" : "顧客下單"));
        // 通知顧客（M01）：事件在交易 commit 之後才會被處理，下單失敗 rollback 就不會寄信
        eventPublisher.publishEvent(new OrderEvent(order.getOrderNo(), OrderEventType.CREATED));
        if (online) {
            // 排定「逾時未付款自動取消」（M02 的延遲任務）
            eventPublisher.publishEvent(new OrderAwaitingPaymentEvent(order.getOrderNo()));
        }

        return OrderDetailResponse.from(order);
    }

    /**
     * 檢查這位會員的未處理訂單（待付款＋待確認）是否已達上限。
     *
     * <p>為什麼要先鎖會員：只有「先數再建立」的話，同一個人同時送出好幾筆，
     * 每一筆數到的都是舊的數量，全部都會通過。鎖住會員那一列之後，同一個人的下單要排隊，
     * 第二筆會等第一筆的交易結束（commit 後訂單已存在），才數到正確的數量。
     *
     * <p>鎖的順序固定是「會員 → 商品」（扣庫存在後面），不會和其他下單互相等待形成死結。
     */
    private void checkOpenOrderLimit(Long userId) {
        if (maxOpenOrders <= 0) {
            return;
        }
        userRepository.findByIdForUpdate(userId);
        long open = orderRepository.countByUserIdAndStatusIn(userId, OPEN_STATUSES);
        if (open >= maxOpenOrders) {
            throw new BusinessException(ErrorCode.TOO_MANY_OPEN_ORDERS);
        }
    }

    // ===== B09：我的訂單 =====

    /** 我的訂單（新到舊） */
    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> listMyOrders(Long userId, int page, int size) {
        return PageResponse.of(
                orderRepository.findByUserId(userId, PageRequest.of(page - 1, size, NEWEST_FIRST)),
                OrderSummaryResponse::from);
    }

    /** 訂單詳情；別人的訂單和不存在的訂單一律回 404（不透露訂單是否存在） */
    @Transactional(readOnly = true)
    public OrderDetailResponse getMyOrder(Long userId, String orderNo) {
        return OrderDetailResponse.from(findMyOrder(userId, orderNo));
    }

    /**
     * 顧客取消訂單：只有家人還沒確認前（待確認／待付款）可以取消，取消後歸還庫存。
     *
     * <p>和家人同時操作的情況（顧客按取消的同一瞬間，家人按了確認）：
     * 兩邊都讀到「待確認」，但 orders 有 @Version 樂觀鎖，
     * 後送出的 UPDATE 會因為版本號不符而失敗（409「資料已被其他人修改」），整筆回滾，
     * 所以不會出現「已確認卻被取消」或「庫存被歸還兩次」。
     */
    @Transactional
    public OrderDetailResponse cancelMyOrder(Long userId, String orderNo) {
        Order order = findMyOrder(userId, orderNo);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new BusinessException(ErrorCode.INVALID_ORDER_STATUS, "訂單已經取消");
        }
        if (!order.getStatus().isCancellableByCustomer()) {
            throw new BusinessException(ErrorCode.ORDER_CANNOT_CANCEL);
        }

        OrderStatus from = order.transitionTo(OrderStatus.CANCELLED, Instant.now());
        // 先 flush：立刻送出 UPDATE orders ... WHERE version = ?。
        // 版本衝突的話在這裡就失敗，還沒動到庫存（就算動了也會一起回滾，但先失敗比較省事）
        orderRepository.saveAndFlush(order);

        orderStockService.restore(order);
        historyRepository.save(new OrderStatusHistory(
                order, from, OrderStatus.CANCELLED, userRepository.getReferenceById(userId), "顧客取消"));

        return OrderDetailResponse.from(order);
    }

    private Order findMyOrder(Long userId, String orderNo) {
        return orderRepository.findByOrderNoAndUserId(orderNo, userId)
                .orElseThrow(() -> new NotFoundException("找不到訂單"));
    }

    /**
     * 同一個商品在購物車出現兩次（例如前端 bug），合併成一筆。
     * order_items 有 UNIQUE (order_id, product_id)，不合併的話寫入時會失敗。
     */
    private SortedMap<Long, Integer> mergeQuantities(CreateOrderRequest request) {
        SortedMap<Long, Integer> quantities = new TreeMap<>();
        for (CreateOrderRequest.Item item : request.items()) {
            quantities.merge(item.productId(), item.quantity(), Integer::sum);
        }
        quantities.forEach((productId, quantity) -> {
            if (quantity > MAX_QUANTITY_PER_PRODUCT) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                        "單一商品數量不可超過 " + MAX_QUANTITY_PER_PRODUCT + " 件");
            }
        });
        return quantities;
    }

    /** 依運送方式只保留對應的欄位（宅配不存門市、超商不存地址） */
    private void applyShippingInfo(Order order, CreateOrderRequest request) {
        order.setShippingMethod(request.shippingMethod());
        if (request.shippingMethod() == ShippingMethodCode.HOME_DELIVERY) {
            order.setShippingAddress(request.shippingAddress());
        } else {
            order.setCvsBrand(request.cvsBrand());
            order.setCvsStoreCode(request.cvsStoreCode());
            order.setCvsStoreName(request.cvsStoreName());
        }
    }
}
