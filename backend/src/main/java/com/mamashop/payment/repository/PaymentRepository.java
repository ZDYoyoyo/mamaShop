package com.mamashop.payment.repository;

import com.mamashop.payment.entity.Payment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    long countByOrderId(Long orderId);

    /**
     * 只查訂單編號（不載入任何 entity）。付款通知要先用它鎖住訂單，原因見 PaymentService#handleEcpayNotification
     */
    @Query("SELECT p.order.orderNo FROM Payment p WHERE p.merchantTradeNo = :merchantTradeNo")
    Optional<String> findOrderNoByMerchantTradeNo(@Param("merchantTradeNo") String merchantTradeNo);

    Optional<Payment> findByMerchantTradeNo(String merchantTradeNo);

    /**
     * 「待付款」訂單裡還在等結果（PENDING）的付款嘗試，逾時取消前向綠界查詢用。
     * 訂單已經不是待付款（付款成功、已取消）就回傳空的，不用再問綠界
     */
    @Query("SELECT new com.mamashop.payment.repository.PendingAttempt(p.merchantTradeNo, p.amount, p.createdAt) "
            + "FROM Payment p WHERE p.order.orderNo = :orderNo "
            + "AND p.status = com.mamashop.payment.entity.PaymentAttemptStatus.PENDING "
            + "AND p.order.status = com.mamashop.order.entity.OrderStatus.PENDING_PAYMENT "
            + "ORDER BY p.createdAt")
    List<PendingAttempt> findPendingAttempts(@Param("orderNo") String orderNo);
}
