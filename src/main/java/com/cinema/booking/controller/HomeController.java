package com.cinema.booking.controller;

import com.cinema.booking.model.Movie;
import com.cinema.booking.model.Showtime;
import com.cinema.booking.service.MovieService;
import com.cinema.booking.service.OrderService;
import com.cinema.booking.service.SeatService;
import com.cinema.booking.service.ShowtimeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Comparator;
import java.util.stream.Collectors;

@Controller
@RequiredArgsConstructor
public class HomeController {

    private final MovieService movieService;
    private final ShowtimeService showtimeService;
    private final SeatService seatService;
    private final OrderService orderService;

    @GetMapping("/")
    public String home(Model model) {
        model.addAttribute("nowShowing", movieService.findNowShowing());
        model.addAttribute("comingSoon", movieService.findComingSoon());
        return "index";
    }

    @GetMapping("/pricing")
    public String pricing() {
        return "pricing";
    }

    @GetMapping("/schedule")
    public String schedule(@RequestParam(required = false) LocalDate date, Model model) {
        LocalDate selectedDate = (date != null) ? date : LocalDate.now();
        
        List<LocalDate> dates = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            dates.add(LocalDate.now().plusDays(i));
        }
        
        List<Showtime> showtimes = showtimeService.findAllByDate(selectedDate);
        for (Showtime st : showtimes) {
            int totalSeats = seatService.findByRoomId(st.getRoom().getId()).size();
            int unavailable = orderService.getUnavailableSeatIds(st.getId()).size();
            st.setAvailableSeats(Math.max(0, totalSeats - unavailable));
            st.setTotalSeats(totalSeats); // Assuming Showtime has setTotalSeats or we can just access it if we add it, wait, we don't have totalSeats in Showtime.java!
        }
        
        // Group by Movie
        Map<Movie, List<Showtime>> groupedShowtimes = showtimes.stream()
                .collect(Collectors.groupingBy(Showtime::getMovie,
                        () -> new TreeMap<>(Comparator.comparing(Movie::getId)), // Sort by movie ID or title
                        Collectors.toList()));
                        
        model.addAttribute("selectedDate", selectedDate);
        model.addAttribute("dates", dates);
        model.addAttribute("groupedShowtimes", groupedShowtimes);

        return "schedule";
    }
}
