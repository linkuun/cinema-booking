package com.cinema.booking.service;

import com.cinema.booking.dto.*;
import com.cinema.booking.model.Movie;
import com.cinema.booking.model.Showtime;
import com.cinema.booking.model.enums.MovieStatus;
import com.cinema.booking.model.enums.ShowtimeStatus;
import com.cinema.booking.model.enums.SlotType;
import com.cinema.booking.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/**
 * Tính toán các chỉ số hiển thị trên Dashboard Admin (UC-19, BR-38 đến BR-41).
 * Được tối ưu bằng Batching Database Query + Spring Cache (làm mới tối đa sau 60 giây).
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private final PaymentRepository paymentRepository;
    private final TicketRepository ticketRepository;
    private final ShowtimeRepository showtimeRepository;
    private final SeatRepository seatRepository;
    private final MovieRepository movieRepository;
    private final CacheManager cacheManager;

    /**
     * BR-41: dữ liệu Dashboard lưu đệm trong bộ nhớ và không cũ quá 60 giây; đồng thời được xóa ngay khi có đơn
     * chuyển sang PAID (xem OrderService và PayosPaymentService).
     */
    @Scheduled(fixedRate = 60_000)
    public void evictDashboardCache() {
        Cache cache = cacheManager.getCache("dashboardCache");
        if (cache != null) {
            cache.clear();
        }
    }

    /**
     * BR-39: tỷ lệ lấp đầy (%) = tổng vé hợp lệ / tổng số ghế của các phòng của các suất được tính
     * (cộng dồn, không lấy trung bình các tỷ lệ). Không có suất hoặc không có ghế thì trả về 0.
     */
    private double occupancyPercent(List<Showtime> showtimes, Map<Integer, Long> roomSeatsMap,
            Map<Integer, Long> bookedMap) {
        long totalSeats = 0;
        long totalBooked = 0;
        for (Showtime s : showtimes) {
            totalSeats += roomSeatsMap.getOrDefault(s.getRoom().getId(), 0L);
            totalBooked += bookedMap.getOrDefault(s.getId(), 0L);
        }
        return totalSeats > 0 ? (double) totalBooked / totalSeats * 100 : 0;
    }

    private Map<Integer, Long> getRoomSeatCountMap() {
        Map<Integer, Long> map = new HashMap<>();
        List<Object[]> rows = seatRepository.countSeatsGroupedByRoom();
        for (Object[] row : rows) {
            Integer roomId = (Integer) row[0];
            Long count = (Long) row[1];
            map.put(roomId, count);
        }
        return map;
    }

    /** Số vé hợp lệ (BR-16) theo từng suất chiếu. */
    private Map<Integer, Long> getBookedTicketCountMap(List<Integer> showtimeIds) {
        if (showtimeIds == null || showtimeIds.isEmpty()) {
            return Map.of();
        }
        Map<Integer, Long> map = new HashMap<>();
        List<Object[]> rows = ticketRepository.countValidTicketsGroupedByShowtimeIds(showtimeIds);
        for (Object[] row : rows) {
            Integer stId = (Integer) row[0];
            Long count = (Long) row[1];
            map.put(stId, count);
        }
        return map;
    }

    /**
     * PHẦN 1 — 5 chỉ số tổng quan hiển thị dạng thẻ đầu trang Dashboard.
     * Doanh thu và số vé bán tính theo thời điểm thanh toán (BR-38); suất chiếu hôm nay là suất bắt đầu trong ngày.
     */
    @Cacheable(value = "dashboardCache", key = "'getTodayStats'")
    public DashboardStatsDto getTodayStats() {
        LocalDate today = LocalDate.now();
        LocalDateTime startOfDay = today.atStartOfDay();
        LocalDateTime endOfDay = today.atTime(LocalTime.MAX);
        LocalDateTime startOfMonth = today.withDayOfMonth(1).atStartOfDay();

        BigDecimal revenueToday = paymentRepository.sumSuccessAmountBetween(startOfDay, endOfDay);
        BigDecimal revenueThisMonth = paymentRepository.sumSuccessAmountBetween(startOfMonth, endOfDay);
        long ticketsSoldToday = ticketRepository.countValidTicketsPaidBetween(startOfDay, endOfDay);

        List<Showtime> showtimesToday = showtimeRepository.findAllByDate(startOfDay, endOfDay);
        long showtimeCountToday = showtimesToday.size();

        Map<Integer, Long> roomSeatsMap = getRoomSeatCountMap();
        List<Integer> stIds = showtimesToday.stream().map(Showtime::getId).toList();
        Map<Integer, Long> bookedSeatsMap = getBookedTicketCountMap(stIds);
        double occupancyToday = occupancyPercent(showtimesToday, roomSeatsMap, bookedSeatsMap);

        return new DashboardStatsDto(
                revenueToday != null ? revenueToday : BigDecimal.ZERO,
                revenueThisMonth != null ? revenueThisMonth : BigDecimal.ZERO,
                ticketsSoldToday,
                showtimeCountToday,
                occupancyToday);
    }

    /**
     * PHẦN 5.1 — Phim đang chiếu sắp hết hạn (ngày kết thúc do Admin đặt còn 0 đến 7 ngày).
     */
    @Cacheable(value = "dashboardCache", key = "'getDaysRemainingMapForShowingMovies'")
    public Map<Integer, Long> getDaysRemainingMapForShowingMovies() {
        Map<Integer, Long> map = new HashMap<>();
        for (MovieEndingSoonDto dto : getMoviesEndingSoon()) {
            map.put(dto.getMovieId(), dto.getDaysRemaining());
        }
        return map;
    }

    /**
     * BR-40: phim SHOWING có ngày kết thúc do Admin đặt còn từ 0 đến 7 ngày tính từ hôm nay; phim chưa đặt
     * ngày kết thúc không xuất hiện. Sắp theo số ngày còn lại tăng dần.
     */
    @Cacheable(value = "dashboardCache", key = "'getMoviesEndingSoon'")
    public List<MovieEndingSoonDto> getMoviesEndingSoon() {
        LocalDate today = LocalDate.now();
        List<MovieEndingSoonDto> result = new ArrayList<>();

        for (Movie m : movieRepository.findByStatusOrderByReleaseDateDesc(MovieStatus.SHOWING)) {
            if (m.getEndDate() == null) {
                continue;
            }
            long daysRemaining = java.time.temporal.ChronoUnit.DAYS.between(today, m.getEndDate());
            if (daysRemaining >= 0 && daysRemaining <= 7) {
                result.add(new MovieEndingSoonDto(m.getId(), m.getTitle(), daysRemaining));
            }
        }
        result.sort(Comparator.comparingLong(MovieEndingSoonDto::getDaysRemaining));
        return result;
    }

    /**
     * PHẦN 5.2 — Top 5 suất chiếu sắp tới (7 ngày tới) có tỷ lệ lấp đầy thấp nhất.
     */
    @Cacheable(value = "dashboardCache", key = "'getLowOccupancyUpcomingShowtimes'")
    public List<LowOccupancyShowtimeDto> getLowOccupancyUpcomingShowtimes() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime in7Days = now.plusDays(7);

        List<Showtime> upcoming = showtimeRepository.findAllByDate(now, in7Days);
        if (upcoming.isEmpty()) {
            return List.of();
        }

        Map<Integer, Long> roomSeatsMap = getRoomSeatCountMap();
        List<Integer> stIds = upcoming.stream().map(Showtime::getId).toList();
        Map<Integer, Long> bookedSeatsMap = getBookedTicketCountMap(stIds);

        List<LowOccupancyShowtimeDto> result = new ArrayList<>();
        for (Showtime s : upcoming) {
            long totalSeats = roomSeatsMap.getOrDefault(s.getRoom().getId(), 0L);
            if (totalSeats == 0)
                continue;
            long booked = bookedSeatsMap.getOrDefault(s.getId(), 0L);
            double rate = (double) booked / totalSeats * 100;
            result.add(new LowOccupancyShowtimeDto(
                    s.getMovie().getTitle(), s.getRoom().getName(), s.getStartTime(), rate));
        }
        result.sort(Comparator.comparingDouble(LowOccupancyShowtimeDto::getOccupancyRate));
        return result.size() > 5 ? result.subList(0, 5) : result;
    }

    /**
     * PHẦN 2 — Doanh thu từng ngày trong 7 ngày gần nhất (tính cả hôm nay), theo thời điểm thanh toán.
     */
    @Cacheable(value = "dashboardCache", key = "'getRevenueLast7Days'")
    public List<DailyRevenueDto> getRevenueLast7Days() {
        List<DailyRevenueDto> result = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int i = 6; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            LocalDateTime start = day.atStartOfDay();
            LocalDateTime end = day.atTime(LocalTime.MAX);
            BigDecimal revenue = paymentRepository.sumSuccessAmountBetween(start, end);
            result.add(new DailyRevenueDto(day, revenue != null ? revenue : BigDecimal.ZERO));
        }
        return result;
    }

    /**
     * PHẦN 3 — Hiệu suất từng phim đang chiếu: chỉ tính các suất đã bắt đầu (BR-39).
     */
    @Cacheable(value = "dashboardCache", key = "'getMoviePerformance-' + #sortBy + '-' + #order")
    public List<MoviePerformanceDto> getMoviePerformance(String sortBy, String order) {
        List<Movie> showingMovies = movieRepository.findByStatusOrderByReleaseDateDesc(MovieStatus.SHOWING);
        if (showingMovies.isEmpty()) {
            return List.of();
        }

        LocalDateTime now = LocalDateTime.now();

        Map<Integer, Object[]> paidStatsMap = new HashMap<>();
        List<Object[]> paidStatsRows = ticketRepository.findPaidMovieStatsStartedBefore(now);
        for (Object[] row : paidStatsRows) {
            Integer movieId = (Integer) row[0];
            paidStatsMap.put(movieId, row);
        }

        Map<Integer, Long> roomSeatsMap = getRoomSeatCountMap();

        List<Showtime> allShowtimes = new ArrayList<>();
        Map<Integer, List<Showtime>> movieShowtimesMap = new HashMap<>();
        for (Movie m : showingMovies) {
            List<Showtime> started = showtimeRepository.findByMovieId(m.getId()).stream()
                    .filter(s -> s.getStatus() == ShowtimeStatus.SCHEDULED)
                    .filter(s -> !s.getStartTime().isAfter(now))
                    .toList();
            movieShowtimesMap.put(m.getId(), started);
            allShowtimes.addAll(started);
        }
        List<Integer> stIds = allShowtimes.stream().map(Showtime::getId).toList();
        Map<Integer, Long> bookedSeatsMap = getBookedTicketCountMap(stIds);

        List<MoviePerformanceDto> result = new ArrayList<>();
        for (Movie m : showingMovies) {
            Object[] stats = paidStatsMap.get(m.getId());
            BigDecimal totalRevenue = (stats != null && stats[1] != null) ? (BigDecimal) stats[1] : BigDecimal.ZERO;
            long ticketsSold = (stats != null && stats[2] != null) ? (Long) stats[2] : 0L;

            List<Showtime> showtimes = movieShowtimesMap.getOrDefault(m.getId(), List.of());
            double occupancy = occupancyPercent(showtimes, roomSeatsMap, bookedSeatsMap);

            result.add(new MoviePerformanceDto(
                    m.getId(), m.getTitle(), m.getMovieGroup(), totalRevenue, ticketsSold, occupancy));
        }

        // Mặc định sắp theo doanh thu giảm dần
        Comparator<MoviePerformanceDto> comparator = "occupancy".equals(sortBy)
                ? Comparator.comparingDouble(MoviePerformanceDto::getAverageOccupancy)
                : Comparator.comparing(MoviePerformanceDto::getTotalRevenue);
        if (!"asc".equals(order)) {
            comparator = comparator.reversed();
        }
        result.sort(comparator);
        return result;
    }

    /**
     * PHẦN 4.1 — Tỷ lệ lấp đầy theo từng PHÒNG: suất bắt đầu từ 00:00 của 6 ngày trước đến hiện tại (BR-39).
     */
    @Cacheable(value = "dashboardCache", key = "'getRoomOccupancyLast7Days'")
    public List<RoomOccupancyDto> getRoomOccupancyLast7Days() {
        LocalDateTime start = LocalDate.now().minusDays(6).atStartOfDay();
        LocalDateTime end = LocalDateTime.now();

        List<Showtime> showtimes = showtimeRepository.findAllByDate(start, end);
        if (showtimes.isEmpty()) {
            return List.of();
        }

        Map<Integer, Long> roomSeatsMap = getRoomSeatCountMap();
        List<Integer> stIds = showtimes.stream().map(Showtime::getId).toList();
        Map<Integer, Long> bookedSeatsMap = getBookedTicketCountMap(stIds);

        Map<Integer, List<Showtime>> byRoom = new TreeMap<>();
        for (Showtime s : showtimes) {
            byRoom.computeIfAbsent(s.getRoom().getId(), k -> new ArrayList<>()).add(s);
        }

        List<RoomOccupancyDto> result = new ArrayList<>();
        for (List<Showtime> roomShowtimes : byRoom.values()) {
            String roomName = roomShowtimes.get(0).getRoom().getName();
            double occupancy = occupancyPercent(roomShowtimes, roomSeatsMap, bookedSeatsMap);
            result.add(new RoomOccupancyDto(roomName, occupancy, roomShowtimes.size()));
        }
        return result;
    }

    /**
     * PHẦN 4.2 — Tỷ lệ lấp đầy theo từng KHUNG GIỜ (PRIME/NORMAL/LOW) với cùng tập suất như theo phòng (BR-39).
     */
    @Cacheable(value = "dashboardCache", key = "'getSlotTypeOccupancyLast7Days'")
    public List<SlotTypeOccupancyDto> getSlotTypeOccupancyLast7Days() {
        LocalDateTime start = LocalDate.now().minusDays(6).atStartOfDay();
        LocalDateTime end = LocalDateTime.now();

        List<Showtime> showtimes = showtimeRepository.findAllByDate(start, end);
        if (showtimes.isEmpty()) {
            return List.of();
        }

        Map<Integer, Long> roomSeatsMap = getRoomSeatCountMap();
        List<Integer> stIds = showtimes.stream().map(Showtime::getId).toList();
        Map<Integer, Long> bookedSeatsMap = getBookedTicketCountMap(stIds);

        Map<SlotType, List<Showtime>> bySlot = new EnumMap<>(SlotType.class);
        for (Showtime s : showtimes) {
            if (s.getSlotType() != null) {
                bySlot.computeIfAbsent(s.getSlotType(), k -> new ArrayList<>()).add(s);
            }
        }

        List<SlotTypeOccupancyDto> result = new ArrayList<>();
        for (SlotType type : SlotType.values()) {
            List<Showtime> slotShowtimes = bySlot.getOrDefault(type, List.of());
            double occupancy = occupancyPercent(slotShowtimes, roomSeatsMap, bookedSeatsMap);
            result.add(new SlotTypeOccupancyDto(type.name(), occupancy, slotShowtimes.size()));
        }
        return result;
    }
}
