package com.mamashop.payment.repository;

import java.math.BigDecimal;
import java.time.Instant;

/** 還在等結果的付款嘗試（只取查詢綠界需要的欄位，不載入 entity） */
public record PendingAttempt(String merchantTradeNo, BigDecimal amount, Instant createdAt) {
}
