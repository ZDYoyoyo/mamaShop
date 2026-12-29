package com.mamashop.timeout.service;

import com.mamashop.order.service.AdminOrderService;
import com.mamashop.payment.service.PaymentCheck;
import com.mamashop.payment.service.PaymentQueryService;
import com.mamashop.timeout.config.OrderTimeoutConfig;
import com.mamashop.timeout.config.OrderTimeoutProperties;
import com.mamashop.timeout.dto.OrderTimeoutMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * 付款期限到了：<b>先向綠界查詢</b>，確定沒付款才取消並歸還庫存（P01）。
 *
 * <pre>
 *  期限到 ──▶ 向綠界查詢這張訂單還在等結果的付款（PaymentQueryService）
 *              ├─ 已付款 → 補上付款紀錄，訂單改成備貨中（付款通知沒收到也不會被取消）
 *              ├─ 沒付款 → 取消、歸還庫存（autoCancelUnpaid 鎖住訂單、依最新狀態判斷，冪等）
 *              └─ 不確定 → 不取消，過一個付款期限再查；查了 MAX_PAYMENT_CHECKS 次還是不確定 → ERROR，交給人工
 * </pre>
 *
 * <p>「不確定」時寧可讓庫存多被佔住一陣子，也不要把可能已經付款的訂單取消：
 * 取消後才發現付過款，要退款、跟顧客解釋；晚一點取消只是商品晚一點能賣。
 */
@Component
public class OrderPaymentTimeoutListener {

    private static final Logger log = LoggerFactory.getLogger(OrderPaymentTimeoutListener.class);

    /** 最多查幾次（每次間隔一個付款期限，30 分鐘的話是期限後 2 小時內） */
    static final int MAX_PAYMENT_CHECKS = 4;

    private final AdminOrderService adminOrderService;
    private final PaymentQueryService paymentQueryService;
    private final OrderPaymentTimeoutScheduler scheduler;
    private final OrderTimeoutProperties properties;

    public OrderPaymentTimeoutListener(AdminOrderService adminOrderService, PaymentQueryService paymentQueryService,
                                       OrderPaymentTimeoutScheduler scheduler, OrderTimeoutProperties properties) {
        this.adminOrderService = adminOrderService;
        this.paymentQueryService = paymentQueryService;
        this.scheduler = scheduler;
        this.properties = properties;
    }

    @RabbitListener(queues = OrderTimeoutConfig.PAYMENT_TIMEOUT_QUEUE)
    public void handle(OrderTimeoutMessage message) {
        String orderNo = message.orderNo();
        switch (paymentQueryService.checkPendingAttempts(orderNo)) {
            case PAID -> log.info("訂單 {} 付款期限到了，向綠界查詢是已付款，不取消", orderNo);
            case NOT_PAID -> cancel(orderNo);
            case UNKNOWN -> recheckLater(orderNo, message.paymentChecksSoFar() + 1);
        }
    }

    private void cancel(String orderNo) {
        String note = "超過 " + properties.paymentTimeout().toMinutes() + " 分鐘未付款，系統自動取消";
        if (adminOrderService.autoCancelUnpaid(orderNo, note)) {
            log.info("訂單 {} 逾時未付款，已自動取消並歸還庫存", orderNo);
        } else {
            log.info("訂單 {} 已不是「待付款」（已付款或已取消），略過", orderNo);
        }
    }

    private void recheckLater(String orderNo, int checks) {
        if (checks < MAX_PAYMENT_CHECKS && scheduler.scheduleRecheck(orderNo, checks)) {
            log.warn("訂單 {} 付款結果還不確定（第 {} 次查詢），先不取消，{} 後再查", orderNo, checks,
                    properties.paymentTimeout());
            return;
        }
        // 家人要處理：到綠界廠商後台查這筆交易。有付款就等通知或聯絡綠界；確定沒付款再到後台取消訂單
        log.error("訂單 {} 向綠界查了 {} 次付款結果都不確定，沒有自動取消。"
                + "請到綠界廠商後台查詢這張訂單的交易，確定沒付款再到後台取消訂單", orderNo, checks);
    }
}
