package com.cinema.booking.repository;

import com.cinema.booking.model.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TicketRepository extends JpaRepository<Ticket, Integer> {

        @Query("SELECT t.seat.id FROM Ticket t WHERE t.showtime.id = :showtimeId AND t.status <> com.cinema.booking.model.enums.TicketStatus.CANCELLED")
        List<Integer> findBookedSeatIdsByShowtimeId(@Param("showtimeId") Integer showtimeId);

        List<Ticket> findByOrderId(Integer orderId);

        /**
         * Số vé "chặn xoá suất chiếu" (UC-12): vé chưa hủy của đơn đã thanh toán (PAID), hoặc của đơn chờ thanh toán
         * (PENDING) còn hạn giữ ghế (tạo sau {@code pendingCutoff}). Vé của đơn đã hủy hoặc hết hạn không được tính.
         */
        @Query("SELECT COUNT(t) FROM Ticket t WHERE t.showtime.id = :showtimeId "
                        + "AND t.status <> com.cinema.booking.model.enums.TicketStatus.CANCELLED "
                        + "AND (t.order.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PAID "
                        + "OR (t.order.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PENDING "
                        + "AND t.order.createdAt > :pendingCutoff))")
        long countBlockingTickets(@Param("showtimeId") Integer showtimeId,
                        @Param("pendingCutoff") java.time.LocalDateTime pendingCutoff);

        /**
         * Đếm MỌI vé của suất chiếu (kể cả vé đã hủy và vé của đơn chưa thanh toán). KHÔNG dùng để tính tỷ lệ
         * lấp đầy; xem {@link #countValidByShowtimeId} và {@link #countByShowtimeIdAndStatusNot}.
         */
        long countByShowtimeId(Integer showtimeId);

        /** Số vé không bị hủy của suất chiếu (đã thanh toán hoặc đang chờ thanh toán): dùng cho "ghế đã đặt". */
        long countByShowtimeIdAndStatusNot(Integer showtimeId, com.cinema.booking.model.enums.TicketStatus status);

        /**
         * Số "vé hợp lệ" của suất chiếu (BR-16): vé thuộc đơn đã thanh toán (PAID) và chưa bị hủy
         * (UNUSED hoặc USED). Dùng để tính tỷ lệ lấp đầy.
         */
        @Query("SELECT COUNT(t) FROM Ticket t WHERE t.showtime.id = :showtimeId "
                        + "AND t.order.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PAID "
                        + "AND t.status <> com.cinema.booking.model.enums.TicketStatus.CANCELLED")
        long countValidByShowtimeId(@Param("showtimeId") Integer showtimeId);

        /** Số vé hợp lệ (BR-38) của các đơn PAID có thanh toán SUCCESS trong khoảng [start, end], tính theo thời điểm thanh toán. */
        @Query("SELECT COUNT(t) FROM Ticket t WHERE t.order.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PAID "
                        + "AND t.status <> com.cinema.booking.model.enums.TicketStatus.CANCELLED "
                        + "AND EXISTS (SELECT 1 FROM Payment p WHERE p.order = t.order "
                        + "AND p.status = com.cinema.booking.model.enums.PaymentStatus.SUCCESS "
                        + "AND p.paidAt >= :start AND p.paidAt <= :end)")
        long countValidTicketsPaidBetween(@Param("start") java.time.LocalDateTime start,
                        @Param("end") java.time.LocalDateTime end);

        @Query("SELECT t FROM Ticket t WHERE t.showtime.movie.id = :movieId " +
                        "AND t.order.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PAID")
        java.util.List<Ticket> findPaidTicketsByMovieId(@Param("movieId") Integer movieId);

        @Query("SELECT t.showtime.id, COUNT(t) FROM Ticket t WHERE t.showtime.id IN :showtimeIds GROUP BY t.showtime.id")
        List<Object[]> countBookedTicketsGroupedByShowtimeIds(@Param("showtimeIds") List<Integer> showtimeIds);

        /** Như {@link #countValidByShowtimeId} nhưng gộp theo danh sách suất chiếu (dùng cho Dashboard). */
        @Query("SELECT t.showtime.id, COUNT(t) FROM Ticket t WHERE t.showtime.id IN :showtimeIds "
                        + "AND t.order.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PAID "
                        + "AND t.status <> com.cinema.booking.model.enums.TicketStatus.CANCELLED "
                        + "GROUP BY t.showtime.id")
        List<Object[]> countValidTicketsGroupedByShowtimeIds(@Param("showtimeIds") List<Integer> showtimeIds);

        /**
         * Doanh thu và số vé hợp lệ theo phim (BR-38, BR-39): chỉ vé chưa hủy của đơn PAID có thanh toán SUCCESS,
         * thuộc các suất đã bắt đầu (startTime <= now).
         */
        @Query("SELECT t.showtime.movie.id, SUM(t.priceAtPurchase), COUNT(t) "
                        + "FROM Ticket t WHERE t.order.paymentStatus = com.cinema.booking.model.enums.OrderStatus.PAID "
                        + "AND t.status <> com.cinema.booking.model.enums.TicketStatus.CANCELLED "
                        + "AND t.showtime.startTime <= :now "
                        + "AND EXISTS (SELECT 1 FROM Payment p WHERE p.order = t.order "
                        + "AND p.status = com.cinema.booking.model.enums.PaymentStatus.SUCCESS) "
                        + "GROUP BY t.showtime.movie.id")
        List<Object[]> findPaidMovieStatsStartedBefore(@Param("now") java.time.LocalDateTime now);
}
