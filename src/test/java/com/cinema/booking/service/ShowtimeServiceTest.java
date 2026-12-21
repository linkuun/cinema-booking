package com.cinema.booking.service;

import com.cinema.booking.model.Movie;
import com.cinema.booking.model.Showtime;
import com.cinema.booking.model.enums.MovieStatus;
import com.cinema.booking.model.enums.ShowtimeStatus;
import com.cinema.booking.repository.ShowtimeRepository;
import com.cinema.booking.repository.TicketRepository;
import com.cinema.booking.repository.TimeSlotConfigRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** UC-12 (xóa suất) và điều kiện tiên quyết kiểm tra ở server cho UC-12, UC-15, UC-17. */
@ExtendWith(MockitoExtension.class)
class ShowtimeServiceTest {

    private static final String BLOCKED_MESSAGE =
            "Không thể xoá suất chiếu đã có vé bán hoặc đang có đơn chờ thanh toán!";

    @Mock
    private ShowtimeRepository showtimeRepository;
    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private TimeSlotConfigRepository timeSlotConfigRepository;
    @Mock
    private PriceService priceService;
    @InjectMocks
    private ShowtimeService showtimeService;

    private static Showtime showtime(MovieStatus movieStatus, ShowtimeStatus status, LocalDateTime start) {
        Movie movie = new Movie();
        movie.setStatus(movieStatus);
        Showtime s = new Showtime();
        s.setId(1);
        s.setMovie(movie);
        s.setStatus(status);
        s.setStartTime(start);
        return s;
    }

    @Test
    void delete_chanKhiCoVeHopLeHoacDonChoThanhToan() {
        Showtime s = showtime(MovieStatus.SHOWING, ShowtimeStatus.SCHEDULED, LocalDateTime.now().plusDays(1));
        when(showtimeRepository.findById(1)).thenReturn(Optional.of(s));
        when(ticketRepository.countBlockingTickets(eq(1), any(LocalDateTime.class))).thenReturn(2L);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> showtimeService.delete(1));

        assertEquals(BLOCKED_MESSAGE, ex.getMessage());
        verify(showtimeRepository, never()).save(any());
        assertEquals(ShowtimeStatus.SCHEDULED, s.getStatus());
    }

    @Test
    void delete_duocPhepKhiKhongCoVeChan_chuyenCancelled() {
        Showtime s = showtime(MovieStatus.SHOWING, ShowtimeStatus.SCHEDULED, LocalDateTime.now().plusDays(1));
        when(showtimeRepository.findById(1)).thenReturn(Optional.of(s));
        when(ticketRepository.countBlockingTickets(eq(1), any(LocalDateTime.class))).thenReturn(0L);

        showtimeService.delete(1);

        assertEquals(ShowtimeStatus.CANCELLED, s.getStatus());
        verify(showtimeRepository).save(s);
    }

    @Test
    void delete_chanKhiPhimDaKetThuc() {
        Showtime s = showtime(MovieStatus.ENDED, ShowtimeStatus.SCHEDULED, LocalDateTime.now().plusDays(1));
        when(showtimeRepository.findById(1)).thenReturn(Optional.of(s));

        assertThrows(RuntimeException.class, () -> showtimeService.delete(1));

        verify(showtimeRepository, never()).save(any());
    }

    @Test
    void delete_chanKhiSuatDaBatDau() {
        Showtime s = showtime(MovieStatus.SHOWING, ShowtimeStatus.SCHEDULED, LocalDateTime.now().minusHours(1));
        when(showtimeRepository.findById(1)).thenReturn(Optional.of(s));

        assertThrows(RuntimeException.class, () -> showtimeService.delete(1));

        verify(showtimeRepository, never()).save(any());
    }

    @Test
    void assertOpenForSale_chapNhanSuatSapChieu() {
        Showtime s = showtime(MovieStatus.SHOWING, ShowtimeStatus.SCHEDULED, LocalDateTime.now().plusHours(2));
        assertDoesNotThrow(() -> ShowtimeService.assertOpenForSale(s));
    }

    @Test
    void assertOpenForSale_tuChoiSuatDaHuy() {
        Showtime s = showtime(MovieStatus.SHOWING, ShowtimeStatus.CANCELLED, LocalDateTime.now().plusHours(2));
        assertThrows(RuntimeException.class, () -> ShowtimeService.assertOpenForSale(s));
    }

    @Test
    void assertOpenForSale_tuChoiSuatDaBatDau() {
        Showtime s = showtime(MovieStatus.SHOWING, ShowtimeStatus.SCHEDULED, LocalDateTime.now().minusMinutes(5));
        assertThrows(RuntimeException.class, () -> ShowtimeService.assertOpenForSale(s));
    }

    @Test
    void assertOpenForSale_tuChoiPhimDaKetThuc() {
        Showtime s = showtime(MovieStatus.ENDED, ShowtimeStatus.SCHEDULED, LocalDateTime.now().plusHours(2));
        assertThrows(RuntimeException.class, () -> ShowtimeService.assertOpenForSale(s));
    }
}
