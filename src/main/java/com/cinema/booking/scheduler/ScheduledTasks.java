package com.cinema.booking.scheduler;

import com.cinema.booking.service.AutoSchedulingService;
import com.cinema.booking.service.MovieService;
import com.cinema.booking.service.SeatHoldService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

@Component
@EnableScheduling
@RequiredArgsConstructor
@Slf4j
public class ScheduledTasks implements org.springframework.boot.ApplicationRunner {

    @Override
    public void run(org.springframework.boot.ApplicationArguments args) {
        log.info("=== App vừa khởi động — chạy bù lifecycle engine + auto-schedule nếu có ngày bị bỏ lỡ ===");
        movieService.fixInconsistentStatuses();
        movieService.runLifecycleEngine(java.time.LocalDate.now());
        autoSchedulingService.runCatchUpAndSchedule();
    }

    private final SeatHoldService seatHoldService;
    private final MovieService movieService;
    private final AutoSchedulingService autoSchedulingService;
    private final com.cinema.booking.repository.OrderRepository orderRepository;
    private final com.cinema.booking.service.OrderService orderService;

    // Thời gian chờ thanh toán — dùng chung hằng số của OrderService (cũng là hạn giữ ghế và hạn giao dịch payOS).
    private static final long PENDING_ORDER_TIMEOUT_MINUTES = com.cinema.booking.service.OrderService.PAYMENT_WINDOW_MINUTES;

    /**
     * Xóa seat holds hết hạn mỗi 30 giây
     */
    @Scheduled(fixedRate = 30000)
    public void cleanupExpiredHolds() {
        int count = seatHoldService.cleanupExpired();
        if (count > 0) {
            log.info("Đã xóa {} seat hold hết hạn", count);
        }
    }

    /**
     * Dọn các Order còn PENDING quá hạn thanh toán (khách bỏ dở, không quay lại trang
     * thanh toán để kích hoạt luồng huỷ tự động ở BookingController). Nếu không có job
     * này, Ticket của đơn đó mãi mãi ở trạng thái UNUSED và ghế bị "kẹt" vĩnh viễn, dù
     * seat_hold tương ứng đã bị cleanupExpiredHolds() xoá từ lâu.
     */
    @Scheduled(fixedRate = 30000)
    public void cleanupStalePendingOrders() {
        java.time.LocalDateTime cutoff = java.time.LocalDateTime.now().minusMinutes(PENDING_ORDER_TIMEOUT_MINUTES);
        java.util.List<com.cinema.booking.model.Order> staleOrders = orderRepository
                .findByPaymentStatusAndCreatedAtBefore(
                        com.cinema.booking.model.enums.OrderStatus.PENDING, cutoff);

        int count = 0;
        for (com.cinema.booking.model.Order order : staleOrders) {
            try {
                orderService.cancelOrder(order.getId());
                count++;
            } catch (Exception e) {
                log.warn("Không thể tự hủy đơn hàng PENDING quá hạn id={}: {}", order.getId(), e.getMessage());
            }
        }
        if (count > 0) {
            log.info("Đã tự động hủy {} đơn hàng PENDING quá hạn thanh toán", count);
        }
    }

    /**
     * Chạy MỖI NGÀY lúc 00:05 (không còn chỉ đúng thứ Hai) — tự kiểm tra và bù
     * nếu tuần này chưa xử lý, tránh mất trắng cả tuần nếu app tắt đúng lúc.
     */
    @Scheduled(cron = "0 5 0 * * *")
    public void runMovieLifecycle() {
        LocalDate today = LocalDate.now();
        log.info("=== Chạy Movie Lifecycle Engine cho ngày {} ===", today);
        movieService.fixInconsistentStatuses();
        movieService.runLifecycleEngine(today);
        log.info("=== Lifecycle Engine hoàn tất ===");
    }

    /**
     * Chạy mỗi ngày lúc 00:15 (sau lifecycle engine) — tự chạy bù đúng những
     * ngày bị bỏ lỡ (nếu app từng tắt), theo cơ chế cửa sổ trượt N ngày.
     */
    @Scheduled(cron = "0 15 0 * * *")
    public void runAutoScheduling() {
        log.info("=== Auto-schedule (cửa sổ trượt + chạy bù) ===");
        autoSchedulingService.runCatchUpAndSchedule();
    }
}