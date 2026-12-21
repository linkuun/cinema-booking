package com.cinema.booking.repository;

import com.cinema.booking.model.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Integer> {
    List<Payment> findByOrderId(Integer orderId);

    /** Tìm theo mã giao dịch (payOS: "PAYOS-" + orderCode); mã được sinh duy nhất theo thời gian. */
    java.util.Optional<Payment> findFirstByTransactionId(String transactionId);

    @org.springframework.data.jpa.repository.Query("SELECT SUM(p.amount) FROM Payment p WHERE p.status = com.cinema.booking.model.enums.PaymentStatus.SUCCESS "
            + "AND p.order.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PAID "
            + "AND p.paidAt >= :start AND p.paidAt <= :end")
    java.math.BigDecimal sumSuccessAmountBetween(
            @org.springframework.data.repository.query.Param("start") java.time.LocalDateTime start,
            @org.springframework.data.repository.query.Param("end") java.time.LocalDateTime end);
}
