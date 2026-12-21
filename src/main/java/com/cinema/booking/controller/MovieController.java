package com.cinema.booking.controller;

import com.cinema.booking.model.Movie;
import com.cinema.booking.service.MovieService;
import com.cinema.booking.service.ShowtimeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.cinema.booking.service.SeatService;
import com.cinema.booking.service.OrderService;
import com.cinema.booking.model.Showtime;

@Controller
@RequestMapping("/movies")
@RequiredArgsConstructor
public class MovieController {

    private final MovieService movieService;
    private final ShowtimeService showtimeService;
    private final SeatService seatService;
    private final OrderService orderService;

    @GetMapping
    public String listMovies(@RequestParam(required = false) String search,
                             @RequestParam(required = false) String genre,
                             Model model) {
        List<Movie> movies = movieService.findAll();
        
        if (search != null && !search.trim().isEmpty()) {
            movies = movies.stream()
                .filter(m -> m.getTitle().toLowerCase().contains(search.toLowerCase()))
                .collect(Collectors.toList());
        }
        
        if (genre != null && !genre.trim().isEmpty()) {
            movies = movies.stream()
                .filter(m -> m.getGenre() != null && m.getGenre().contains(genre))
                .collect(Collectors.toList());
        }

        model.addAttribute("movies", movies);
        model.addAttribute("search", search);
        model.addAttribute("genres", List.of("Hành động", "Kinh dị", "Hài hước", "Tình cảm", "Viễn tưởng", "Hoạt hình"));
        model.addAttribute("selectedGenre", genre);
        
        return "movies/list";
    }

    @GetMapping("/{id}")
    public String movieDetails(@PathVariable Integer id,
                               @RequestParam(required = false) LocalDate date,
                               Model model) {
        Movie movie = movieService.findById(id)
                .orElseThrow(() -> new RuntimeException("Phim không tồn tại!"));

        LocalDate selectedDate = (date != null) ? date : LocalDate.now();
        
        List<LocalDate> dates = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            dates.add(LocalDate.now().plusDays(i));
        }

        model.addAttribute("movie", movie);
        model.addAttribute("selectedDate", selectedDate);
        model.addAttribute("dates", dates);
        
        List<Showtime> showtimes = showtimeService.findByMovieAndDate(id, selectedDate);
        for (Showtime st : showtimes) {
            int totalSeats = seatService.findByRoomId(st.getRoom().getId()).size();
            int unavailable = orderService.getUnavailableSeatIds(st.getId()).size();
            st.setAvailableSeats(Math.max(0, totalSeats - unavailable));
        }
        model.addAttribute("showtimes", showtimes);

        return "movies/detail";
    }
}
