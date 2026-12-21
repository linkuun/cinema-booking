package com.cinema.booking.repository;

import com.cinema.booking.model.Movie;
import com.cinema.booking.model.enums.MovieStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MovieRepository extends JpaRepository<Movie, Integer> {
    List<Movie> findByStatusOrderByReleaseDateDesc(MovieStatus status);
}
