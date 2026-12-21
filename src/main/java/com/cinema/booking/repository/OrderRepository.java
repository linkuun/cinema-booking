package com.cinema.booking.repository;

import com.cinema.booking.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OrderRepository extends JpaRepository<Order, Integer> {
        List<Order> findByCustomerIdOrderByCreatedAtDesc(Integer customerId);

        boolean existsByBookingCode(String bookingCode);

        java.util.Optional<Order> findByBookingCode(String bookingCode);

        List<Order> findByCustomer_PhoneOrderByCreatedAtDesc(String phone);

        @org.springframework.data.jpa.repository.Query("SELECT SUM(o.totalAmount) FROM Order o WHERE o.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PAID")
        java.math.BigDecimal sumTotalRevenue();

        @org.springframework.data.jpa.repository.Query("SELECT SUM(o.totalAmount) FROM Order o WHERE o.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PAID AND o.createdAt >= :startOfDay AND o.createdAt <= :endOfDay")
        java.math.BigDecimal sumRevenueBetween(
                        @org.springframework.data.repository.query.Param("startOfDay") java.time.LocalDateTime startOfDay,
                        @org.springframework.data.repository.query.Param("endOfDay") java.time.LocalDateTime endOfDay);

        @org.springframework.data.jpa.repository.Query("SELECT COUNT(o) FROM Order o WHERE o.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PAID AND o.createdAt >= :startOfDay AND o.createdAt <= :endOfDay")
        Long countPaidOrdersBetween(
                        @org.springframework.data.repository.query.Param("startOfDay") java.time.LocalDateTime startOfDay,
                        @org.springframework.data.repository.query.Param("endOfDay") java.time.LocalDateTime endOfDay);

        // Các đơn hàng PENDING đã tạo trước mốc thời gian cutoff — dùng để dọn dẹp đơn
        // hàng bị bỏ dở (khách đóng tab giữa chừng, không bao giờ quay lại trang thanh
        // toán) mà seat_hold đã bị tiến trình nền xoá riêng nhưng Order/Ticket thì chưa.
        List<Order> findByPaymentStatusAndCreatedAtBefore(
                        com.cinema.booking.model.enums.OrderStatus paymentStatus,
                        java.time.LocalDateTime cutoff);

        // Khóa dòng (PESSIMISTIC_WRITE) để xác nhận thanh toán và hủy đơn quá hạn luôn chạy tuần tự,
        // tránh tình huống vừa PAID vừa CANCELLED khi payOS gọi về sát thời điểm hết hạn.
        @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
        @org.springframework.data.jpa.repository.Query("SELECT o FROM Order o WHERE o.id = :id")
        java.util.Optional<Order> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Integer id);
}
