package com.cinema.booking.repository;

import com.cinema.booking.model.Showtime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface ShowtimeRepository extends JpaRepository<Showtime, Integer> {

    boolean existsByRoomId(Integer roomId);

    @Query("SELECT s FROM Showtime s WHERE s.movie.id = :movieId AND s.startTime >= :startOfDay AND s.startTime < :endOfDay AND s.status = com.cinema.booking.model.enums.ShowtimeStatus.SCHEDULED")
    List<Showtime> findByMovieIdAndDate(@Param("movieId") Integer movieId,
            @Param("startOfDay") LocalDateTime startOfDay, @Param("endOfDay") LocalDateTime endOfDay);

    List<Showtime> findByMovieId(Integer movieId);

    @Query("SELECT s FROM Showtime s WHERE s.movie.id = :movieId AND s.startTime >= :now AND s.status = com.cinema.booking.model.enums.ShowtimeStatus.SCHEDULED")
    List<Showtime> findUpcomingByMovie(@Param("movieId") Integer movieId, @Param("now") LocalDateTime now);

    @Query("SELECT s FROM Showtime s WHERE s.room.id = :roomId AND s.startTime >= :startOfDay AND s.startTime < :endOfDay AND s.status = com.cinema.booking.model.enums.ShowtimeStatus.SCHEDULED")
    List<Showtime> findByRoomIdAndDate(@Param("roomId") Integer roomId, @Param("startOfDay") LocalDateTime startOfDay,
            @Param("endOfDay") LocalDateTime endOfDay);

    @Query("SELECT s FROM Showtime s WHERE s.startTime >= :startOfDay AND s.startTime < :endOfDay AND s.status = com.cinema.booking.model.enums.ShowtimeStatus.SCHEDULED ORDER BY s.startTime")
    List<Showtime> findAllByDate(@Param("startOfDay") LocalDateTime startOfDay,
            @Param("endOfDay") LocalDateTime endOfDay);

    @Query("SELECT s FROM Showtime s WHERE s.room.id = :roomId AND s.status <> com.cinema.booking.model.enums.ShowtimeStatus.CANCELLED AND ((s.startTime < :endTime AND s.endTime > :startTime))")
    List<Showtime> findOverlappingShowtimes(@Param("roomId") Integer roomId,
            @Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);

    // Các suất chiếu ĐÃ KẾT THÚC (endTime <= now) của một phim, trong cửa sổ [from, now) —
    // dùng để tính tỷ lệ lấp đầy 7 ngày gần nhất cho engine tự động điều chỉnh nhóm phim.
    // Lưu ý: suất chiếu chỉ có hai trạng thái SCHEDULED và CANCELLED nên chỉ cần loại CANCELLED.
    @Query("SELECT s FROM Showtime s WHERE s.movie.id = :movieId AND s.status <> com.cinema.booking.model.enums.ShowtimeStatus.CANCELLED AND s.endTime > :from AND s.endTime <= :now")
    List<Showtime> findEndedByMovieBetween(@Param("movieId") Integer movieId,
            @Param("from") LocalDateTime from, @Param("now") LocalDateTime now);
}
