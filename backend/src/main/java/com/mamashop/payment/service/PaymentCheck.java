package com.mamashop.payment.service;

/** 逾時取消前向綠界查詢的結果（{@link PaymentQueryService}） */
public enum PaymentCheck {
    /** 查到已付款，訂單已改成備貨中：不取消 */
    PAID,
    /** 確定沒付款（或根本沒開過付款頁）：可以取消 */
    NOT_PAID,
    /** 還不能確定（綠界還在處理、查詢失敗、回應不可信）：先不取消，稍後再查 */
    UNKNOWN
}
