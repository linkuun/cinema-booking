package com.cinema.booking.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.SneakyThrows;
import com.cinema.booking.dto.SeatDto;
import com.cinema.booking.model.*;
import com.cinema.booking.model.enums.TicketStatus;
import com.cinema.booking.repository.TicketRepository;
import com.cinema.booking.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.time.LocalDateTime;
import java.util.*;

@Controller
@RequestMapping("/employee")
@RequiredArgsConstructor
public class EmployeeController {

    private final MovieService movieService;
    private final ShowtimeService showtimeService;
    private final SeatService seatService;
    private final UserService userService;
    private final OrderService orderService;
    private final PriceService priceService;
    private final ObjectMapper objectMapper;

    @GetMapping("/sell-ticket")
    public String sellTicket(Model model) {
        List<Movie> movies = movieService.findNowShowing();
        java.time.LocalDate today = java.time.LocalDate.now();
        java.time.LocalDateTime now = java.time.LocalDateTime.now();

        Map<Integer, List<Showtime>> todayShowtimesByMovie = new LinkedHashMap<>();
        for (Movie m : movies) {
            List<Showtime> showtimes = showtimeService.findByMovieAndDate(m.getId(), today);
            showtimes.removeIf(st -> st.getEndTime() != null && st.getEndTime().isBefore(now));
            showtimes.sort(Comparator.comparing(Showtime::getStartTime));
            for (Showtime st : showtimes) {
                int totalSeats = seatService.findByRoomId(st.getRoom().getId()).size();
                int unavailable = orderService.getUnavailableSeatIds(st.getId()).size();
                st.setAvailableSeats(Math.max(0, totalSeats - unavailable));
            }
            todayShowtimesByMovie.put(m.getId(), showtimes);
        }

        model.addAttribute("movies", movies);
        model.addAttribute("todayShowtimesByMovie", todayShowtimesByMovie);
        model.addAttribute("today", today);
        model.addAttribute("now", now);
        return "employee/sell-ticket";
    }

    @GetMapping("/movies/{id}")
    public String movieDetails(@PathVariable Integer id,
            @RequestParam(required = false) java.time.LocalDate date,
            Model model) {
        Movie movie = movieService.findById(id)
                .orElseThrow(() -> new RuntimeException("Phim không tồn tại!"));

        java.time.LocalDate selectedDate = (date != null) ? date : java.time.LocalDate.now();

        List<java.time.LocalDate> dates = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            dates.add(java.time.LocalDate.now().plusDays(i));
        }

        model.addAttribute("movie", movie);
        model.addAttribute("selectedDate", selectedDate);
        model.addAttribute("dates", dates);

        java.time.LocalDateTime now = java.time.LocalDateTime.now();

        List<Showtime> showtimes = showtimeService.findByMovieAndDate(id, selectedDate);
        showtimes.removeIf(st -> st.getEndTime() != null && st.getEndTime().isBefore(now));
        for (Showtime st : showtimes) {
            int totalSeats = seatService.findByRoomId(st.getRoom().getId()).size();
            int unavailable = orderService.getUnavailableSeatIds(st.getId()).size();
            st.setAvailableSeats(Math.max(0, totalSeats - unavailable));
        }
        model.addAttribute("showtimes", showtimes);
        model.addAttribute("now", now);

        return "employee/movie-detail";
    }

    @GetMapping("/booking/seats/{showtimeId}")
    public String selectSeats(@PathVariable Integer showtimeId, Model model) {
        Showtime showtime = showtimeService.findById(showtimeId)
                .orElseThrow(() -> new RuntimeException("Suất chiếu không tồn tại!"));

        List<Seat> seats = seatService.findByRoomId(showtime.getRoom().getId());
        Set<Integer> unavailableIds = orderService.getUnavailableSeatIds(showtimeId);

        List<SeatDto> seatDtos = seats.stream()
                .map(seat -> new SeatDto(seat.getId(), seat.getRowLabel(),
                        seat.getColLabel() != null ? seat.getColLabel().intValue() : null,
                        seat.getSeatType().name()))
                .toList();

        String seatDtosJson = toJson(seatDtos);
        String unavailableIdsJson = toJson(unavailableIds);

        com.cinema.booking.model.enums.DayType dayType = priceService
                .resolveDayType(showtime.getStartTime().toLocalDate());
        java.math.BigDecimal priceNormal = priceService.getPrice(com.cinema.booking.model.enums.SeatType.NORMAL,
                dayType);
        java.math.BigDecimal priceVip = priceService.getPrice(com.cinema.booking.model.enums.SeatType.VIP, dayType);
        java.math.BigDecimal priceCouple = priceService.getPrice(com.cinema.booking.model.enums.SeatType.COUPLE,
                dayType);

        model.addAttribute("seatDtosJson", seatDtosJson.toString());
        model.addAttribute("unavailableIdsJson", unavailableIdsJson.toString());

        model.addAttribute("priceNormal", priceNormal);
        model.addAttribute("priceVip", priceVip);
        model.addAttribute("priceCouple", priceCouple);

        model.addAttribute("showtime", showtime);
        model.addAttribute("screen", showtime.getRoom());
        model.addAttribute("movie", showtime.getMovie());

        return "employee/seat-selection";
    }

    @GetMapping("/orders/{orderId}/receipt")
    public String walkInReceipt(@PathVariable Integer orderId, Model model) {
        Order order = orderService.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Đơn hàng không tồn tại!"));
        List<Ticket> tickets = orderService.findTicketsByOrderId(orderId);

        Showtime showtime = null;
        Movie movie = null;
        Room room = null;
        if (!tickets.isEmpty()) {
            showtime = tickets.get(0).getShowtime();
            movie = showtime.getMovie();
            room = showtime.getRoom();
        }

        model.addAttribute("order", order);
        model.addAttribute("tickets", tickets);
        model.addAttribute("showtime", showtime);
        model.addAttribute("movie", movie);
        model.addAttribute("room", room);

        return "employee/receipt";
    }

    @SneakyThrows
    private String toJson(Object value) {
        return objectMapper.writeValueAsString(value);
    }

}
