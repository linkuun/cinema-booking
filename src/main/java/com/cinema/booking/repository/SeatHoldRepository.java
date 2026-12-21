package com.cinema.booking.repository;

import com.cinema.booking.model.SeatHold;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface SeatHoldRepository extends JpaRepository<SeatHold, Integer> {

    @Query("SELECT sh.seat.id FROM SeatHold sh WHERE sh.showtime.id = :showtimeId AND sh.expiresAt > :now AND sh.status IN (com.cinema.booking.model.enums.SeatHoldStatus.HOLDING, com.cinema.booking.model.enums.SeatHoldStatus.PROCESSING_PAYMENT)")
    List<Integer> findHeldSeatIdsByShowtimeId(@Param("showtimeId") Integer showtimeId, @Param("now") LocalDateTime now);

    @Modifying
    @Query("DELETE FROM SeatHold sh WHERE sh.showtime.id = :showtimeId AND sh.heldByUser.id = :userId")
    void deleteByShowtimeIdAndUserId(@Param("showtimeId") Integer showtimeId, @Param("userId") Integer userId);

    @Modifying
    @Query("DELETE FROM SeatHold sh WHERE sh.showtime.id = :showtimeId AND sh.seat.id = :seatId")
    void deleteByShowtimeIdAndSeatId(@Param("showtimeId") Integer showtimeId, @Param("seatId") Integer seatId);

    // Xoá thẳng các seat_hold đã hết hạn (không còn UPDATE sang RELEASED vì không
    // nơi nào
    // đọc lại trạng thái đó). Lọc theo CẢ HOLDING lẫn PROCESSING_PAYMENT — vì luồng
    // đặt vé
    // thật (OrderService.createPendingOrder) tạo seat_hold thẳng ở
    // PROCESSING_PAYMENT, không
    // đi qua HOLDING. Trước khi sửa, query này chỉ lọc HOLDING nên gần như không
    // xoá được gì
    // trong vận hành thực tế.
    @Modifying
    @Query("DELETE FROM SeatHold sh WHERE sh.expiresAt <= :now AND sh.status IN (com.cinema.booking.model.enums.SeatHoldStatus.HOLDING, com.cinema.booking.model.enums.SeatHoldStatus.PROCESSING_PAYMENT)")
    int releaseExpiredHolds(@Param("now") LocalDateTime now);
}
