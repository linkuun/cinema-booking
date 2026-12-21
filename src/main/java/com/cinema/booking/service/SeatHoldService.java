package com.cinema.booking.service;

import com.cinema.booking.repository.SeatHoldRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class SeatHoldService {

    private final SeatHoldRepository seatHoldRepository;

    // Duy nhất method này thực sự được dùng (gọi từ
    // ScheduledTasks.cleanupExpiredHolds()).
    // Các method cũ (holdSeats, releaseHolds, getHeldSeatIds) đã bị xoá vì không có
    // nơi nào
    // gọi tới — luồng đặt vé thật tạo/xoá seat_hold trực tiếp qua OrderService,
    // không qua
    // service này.
    @Transactional
    public int cleanupExpired() {
        return seatHoldRepository.releaseExpiredHolds(LocalDateTime.now());
    }
}