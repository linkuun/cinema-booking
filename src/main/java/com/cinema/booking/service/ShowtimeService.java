package com.cinema.booking.service;

import com.cinema.booking.model.Showtime;
import com.cinema.booking.model.TimeSlotConfig;
import com.cinema.booking.model.enums.DayType;
import com.cinema.booking.model.enums.SlotType;
import com.cinema.booking.repository.ShowtimeRepository;
import com.cinema.booking.repository.TimeSlotConfigRepository;
import com.cinema.booking.repository.HolidayRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.*;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ShowtimeService {

    private final ShowtimeRepository showtimeRepository;
    private final com.cinema.booking.repository.TicketRepository ticketRepository;
    private final TimeSlotConfigRepository timeSlotConfigRepository;
    private final PriceService priceService;

    public List<Showtime> findByMovieAndDate(Integer movieId, LocalDate date) {
        LocalDateTime startOfDay = date.atStartOfDay();
        LocalDateTime endOfDay = date.atTime(LocalTime.MAX);
        return showtimeRepository.findByMovieIdAndDate(movieId, startOfDay, endOfDay);
    }

    public List<Showtime> findUpcomingByMovie(Integer movieId) {
        return showtimeRepository.findUpcomingByMovie(movieId, LocalDateTime.now());
    }

    public List<Showtime> findByRoomAndDate(Integer roomId, LocalDate date) {
        LocalDateTime startOfDay = date.atStartOfDay();
        LocalDateTime endOfDay = date.atTime(LocalTime.MAX);
        return showtimeRepository.findByRoomIdAndDate(roomId, startOfDay, endOfDay);
    }

    public Optional<Showtime> findById(Integer id) {
        return showtimeRepository.findById(id);
    }

    /**
     * Điều kiện tiên quyết để bán vé (UC-15, UC-17), kiểm tra ở server: suất chiếu đang SCHEDULED, chưa diễn ra
     * và phim chưa ENDED. Ném RuntimeException với thông báo hiển thị cho người dùng.
     */
    public static void assertOpenForSale(Showtime showtime) {
        if (showtime.getStatus() != com.cinema.booking.model.enums.ShowtimeStatus.SCHEDULED) {
            throw new RuntimeException("Suất chiếu đã bị hủy, không thể đặt vé!");
        }
        if (!showtime.getStartTime().isAfter(LocalDateTime.now())) {
            throw new RuntimeException("Suất chiếu đã bắt đầu, không thể đặt vé!");
        }
        if (showtime.getMovie() != null
                && showtime.getMovie().getStatus() == com.cinema.booking.model.enums.MovieStatus.ENDED) {
            throw new RuntimeException("Phim đã kết thúc chiếu, không thể đặt vé!");
        }
    }

    public Showtime save(Showtime showtime) {
        // UC-12: chỉ thêm/sửa suất cho phim chưa ENDED
        if (showtime.getMovie() != null
                && showtime.getMovie().getStatus() == com.cinema.booking.model.enums.MovieStatus.ENDED) {
            throw new RuntimeException("Phim đã kết thúc chiếu, không thể thêm suất chiếu!");
        }
        if (showtime.getMovie() != null && showtime.getStartTime() != null) {
            int blockMinutes = showtime.getMovie().getDuration() + 15;
            showtime.setEndTime(showtime.getStartTime().plusMinutes(blockMinutes));
        }

        if (showtime.getRoom() != null && showtime.getStartTime() != null && showtime.getEndTime() != null) {
            List<Showtime> overlapping = showtimeRepository.findOverlappingShowtimes(
                    showtime.getRoom().getId(),
                    showtime.getStartTime(),
                    showtime.getEndTime());
            if (showtime.getId() != null) {
                overlapping = overlapping.stream().filter(s -> !s.getId().equals(showtime.getId()))
                        .collect(java.util.stream.Collectors.toList());
            }
            if (!overlapping.isEmpty()) {
                throw new RuntimeException("Suất chiếu bị trùng giờ với suất chiếu khác trong cùng phòng!");
            }
        }

        if (showtime.getStartTime() != null) {
            showtime.setSlotType(
                    detectSlotType(showtime.getStartTime().toLocalTime(), showtime.getStartTime().toLocalDate()));
        }
        return showtimeRepository.save(showtime);
    }

    /**
     * UC-12 (AC1): xoá mềm suất chiếu (chuyển CANCELLED). Điều kiện kiểm tra ở server: phim chưa ENDED; suất đang
     * SCHEDULED và chưa chiếu; chưa có vé hợp lệ (vé của đơn PAID) và không có đơn chờ thanh toán còn hạn giữ ghế.
     * Vé của đơn đã hủy hoặc hết hạn không được tính.
     */
    @org.springframework.transaction.annotation.Transactional
    public void delete(Integer id) {
        Showtime showtime = showtimeRepository.findById(id).orElse(null);
        if (showtime == null) {
            return;
        }
        if (showtime.getMovie() != null
                && showtime.getMovie().getStatus() == com.cinema.booking.model.enums.MovieStatus.ENDED) {
            throw new RuntimeException("Phim đã kết thúc chiếu, không thể xoá suất chiếu!");
        }
        if (showtime.getStatus() != com.cinema.booking.model.enums.ShowtimeStatus.SCHEDULED) {
            throw new RuntimeException("Suất chiếu đã được hủy trước đó!");
        }
        if (!showtime.getStartTime().isAfter(LocalDateTime.now())) {
            throw new RuntimeException("Suất chiếu đã bắt đầu, không thể xoá!");
        }
        LocalDateTime pendingCutoff = LocalDateTime.now().minusMinutes(OrderService.PAYMENT_WINDOW_MINUTES);
        if (ticketRepository.countBlockingTickets(id, pendingCutoff) > 0) {
            throw new RuntimeException("Không thể xoá suất chiếu đã có vé bán hoặc đang có đơn chờ thanh toán!");
        }
        showtime.setStatus(com.cinema.booking.model.enums.ShowtimeStatus.CANCELLED);
        showtimeRepository.save(showtime);
    }

    public List<Showtime> findAll() {
        return showtimeRepository.findAll();
    }

    public List<Showtime> findAllByDate(LocalDate date) {
        LocalDateTime startOfDay = date.atStartOfDay();
        LocalDateTime endOfDay = date.atTime(LocalTime.MAX);
        return showtimeRepository.findAllByDate(startOfDay, endOfDay);
    }

    /**
     * Xác định loại ngày (WEEKDAY/WEEKEND/HOLIDAY) dựa trên danh sách Ngày Lễ do
     * Admin cấu hình.
     */
    public DayType resolveDayType(LocalDate date) {
        return priceService.resolveDayType(date);
    }

    /**
     * Xác định loại khung giờ (PRIME/NORMAL/LOW) trước tiên dựa trên cấu hình Admin
     * đã
     * thiết lập ở trang Giá Vé (time_slot_configs). Nếu chưa có cấu hình phù hợp,
     * dùng lại quy tắc mặc định làm phương án dự phòng.
     */
    public SlotType detectSlotType(LocalTime time, LocalDate date) {
        DayType dayType = resolveDayType(date);

        // Khung giờ chỉ có hai loại ngày (ngày thường, cuối tuần); ngày lễ dùng khung giờ cuối tuần.
        // Riêng giá vé vẫn dùng loại ngày HOLIDAY (xem PriceService).
        DayType slotDayType = dayType == DayType.HOLIDAY ? DayType.WEEKEND : dayType;

        List<TimeSlotConfig> configs = timeSlotConfigRepository.findByDayType(slotDayType);
        for (TimeSlotConfig cfg : configs) {
            if (isWithinRange(time, cfg.getStartTime(), cfg.getEndTime())) {
                return cfg.getSlotType();
            }
        }

        return detectSlotTypeDefault(time, slotDayType != DayType.WEEKDAY);
    }

    private boolean isWithinRange(LocalTime time, LocalTime start, LocalTime end) {
        if (start == null || end == null)
            return false;
        if (start.isBefore(end)) {
            return !time.isBefore(start) && time.isBefore(end);
        }
        // Khung giờ qua nửa đêm (vd 22:00 -> 02:00)
        return !time.isBefore(start) || time.isBefore(end);
    }

    private SlotType detectSlotTypeDefault(LocalTime time, boolean isWeekendOrHoliday) {
        int hour = time.getHour();
        if (isWeekendOrHoliday) {
            if (hour >= 10 && hour < 23)
                return SlotType.PRIME;
            return SlotType.LOW;
        } else {
            if (hour >= 17 && hour < 22)
                return SlotType.PRIME;
            if ((hour >= 13 && hour < 17) || (hour >= 22))
                return SlotType.NORMAL;
            return SlotType.LOW;
        }
    }
}
