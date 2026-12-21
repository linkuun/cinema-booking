package com.cinema.booking.repository;

import com.cinema.booking.model.MovieGroupHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MovieGroupHistoryRepository extends JpaRepository<MovieGroupHistory, Integer> {
    List<MovieGroupHistory> findByMovieIdOrderByChangedAtDesc(Integer movieId);

    boolean existsByMovieIdAndWeekStartAndChangeReasonIn(
            Integer movieId, java.time.LocalDate weekStart,
            List<com.cinema.booking.model.enums.ChangeReason> reasons);
}
