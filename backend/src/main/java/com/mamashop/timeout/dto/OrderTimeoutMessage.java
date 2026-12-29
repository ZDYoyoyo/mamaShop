package com.mamashop.timeout.dto;

/**
 * 延遲任務的訊息內容：只放訂單編號，處理時再查最新的訂單。
 *
 * @param paymentChecks 未付款取消：已經向綠界查過幾次、結果都不確定（第一次是 null）。
 *                      用 Integer 不用 int：佇列裡還在等的舊訊息沒有這個欄位
 */
public record OrderTimeoutMessage(String orderNo, Integer paymentChecks) {

    public OrderTimeoutMessage(String orderNo) {
        this(orderNo, null);
    }

    public int paymentChecksSoFar() {
        return paymentChecks == null ? 0 : paymentChecks;
    }
}
