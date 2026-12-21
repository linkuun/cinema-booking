package com.cinema.booking.service;

import com.cinema.booking.dto.DashboardStatsDto;
import com.cinema.booking.dto.MovieEndingSoonDto;
import com.cinema.booking.model.Movie;
import com.cinema.booking.model.Room;
import com.cinema.booking.model.Showtime;
import com.cinema.booking.model.enums.MovieStatus;
import com.cinema.booking.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** UC-19: doanh thu, tỷ lệ lấp đầy (BR-38, BR-39), phim sắp hết hạn (BR-40), làm mới đệm (BR-41). */
@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private ShowtimeRepository showtimeRepository;
    @Mock
    private SeatRepository seatRepository;
    @Mock
    private MovieRepository movieRepository;
    @Mock
    private CacheManager cacheManager;
    @InjectMocks
    private DashboardService dashboardService;

    private static Showtime showtime(int id, int roomId) {
        Room room = new Room();
        room.setId(roomId);
        Showtime s = new Showtime();
        s.setId(id);
        s.setRoom(room);
        return s;
    }

    @Test
    void todayStats_tyLeLapDayLaTongVeChiaTongGhe_khongTrungBinhCacTyLe() {
        when(paymentRepository.sumSuccessAmountBetween(any(), any())).thenReturn(new BigDecimal("500000"));
        when(ticketRepository.countValidTicketsPaidBetween(any(), any())).thenReturn(3L);
        when(showtimeRepository.findAllByDate(any(), any())).thenReturn(List.of(showtime(10, 1), showtime(11, 2)));
        // Phòng 1 có 77 ghế, phòng 2 có 100 ghế
        when(seatRepository.countSeatsGroupedByRoom())
                .thenReturn(List.of(new Object[] { 1, 77L }, new Object[] { 2, 100L }));
        // Suất 10 kín 77 vé, suất 11 không có vé
        when(ticketRepository.countValidTicketsGroupedByShowtimeIds(any()))
                .thenReturn(List.<Object[]>of(new Object[] { 10, 77L }));

        DashboardStatsDto stats = dashboardService.getTodayStats();

        assertEquals(new BigDecimal("500000"), stats.getRevenueToday());
        assertEquals(3L, stats.getTicketsSoldToday());
        assertEquals(2L, stats.getShowtimesToday());
        // 77 / 177 = 43,50% (trung bình hai tỷ lệ sẽ là 50%)
        assertEquals(43.50, stats.getAverageOccupancyToday(), 0.01);
    }

    @Test
    void todayStats_khongCoDuLieu_cacChiSoBangKhong() {
        when(paymentRepository.sumSuccessAmountBetween(any(), any())).thenReturn(null);
        when(ticketRepository.countValidTicketsPaidBetween(any(), any())).thenReturn(0L);
        when(showtimeRepository.findAllByDate(any(), any())).thenReturn(List.of());
        when(seatRepository.countSeatsGroupedByRoom()).thenReturn(List.of());

        DashboardStatsDto stats = dashboardService.getTodayStats();

        assertEquals(BigDecimal.ZERO, stats.getRevenueToday());
        assertEquals(BigDecimal.ZERO, stats.getRevenueThisMonth());
        assertEquals(0L, stats.getShowtimesToday());
        assertEquals(0.0, stats.getAverageOccupancyToday(), 0.0001);
    }

    private static Movie movie(int id, String title, LocalDate endDate) {
        Movie m = new Movie();
        m.setId(id);
        m.setTitle(title);
        m.setEndDate(endDate);
        m.setStatus(MovieStatus.SHOWING);
        return m;
    }

    @Test
    void moviesEndingSoon_chiLayPhimCoNgayKetThucTu0Den7Ngay() {
        LocalDate today = LocalDate.now();
        when(movieRepository.findByStatusOrderByReleaseDateDesc(MovieStatus.SHOWING)).thenReturn(List.of(
                movie(1, "Hôm nay", today),
                movie(2, "Sau ba ngày", today.plusDays(3)),
                movie(3, "Sau tám ngày", today.plusDays(8)),
                movie(4, "Quá hạn", today.minusDays(1)),
                movie(5, "Chưa đặt ngày kết thúc", null)));

        List<MovieEndingSoonDto> result = dashboardService.getMoviesEndingSoon();

        assertEquals(2, result.size());
        assertEquals(1, result.get(0).getMovieId());
        assertEquals(0L, result.get(0).getDaysRemaining());
        assertEquals(2, result.get(1).getMovieId());
        assertEquals(3L, result.get(1).getDaysRemaining());
    }

    @Test
    void evictDashboardCache_xoaDem() {
        Cache cache = org.mockito.Mockito.mock(Cache.class);
        when(cacheManager.getCache("dashboardCache")).thenReturn(cache);

        dashboardService.evictDashboardCache();

        verify(cache).clear();
    }
}
