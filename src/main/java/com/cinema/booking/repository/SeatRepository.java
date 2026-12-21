package com.cinema.booking.repository;

import com.cinema.booking.model.Seat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public interface SeatRepository extends JpaRepository<Seat, Integer> {
    List<Seat> findByRoomIdOrderByRowLabelAscColLabelAsc(Integer roomId);
    List<Seat> findByIdIn(List<Integer> ids);
    long countByRoomId(Integer roomId);
    long countByRoomIdAndSeatType(Integer roomId, com.cinema.booking.model.enums.SeatType seatType);

    @Query("SELECT s.seatType, COUNT(s) FROM Seat s WHERE s.room.id = :roomId GROUP BY s.seatType")
    List<Object[]> countSeatsByTypeForRoom(@Param("roomId") Integer roomId);

    @Query("SELECT s.room.id, COUNT(s) FROM Seat s GROUP BY s.room.id")
    List<Object[]> countSeatsGroupedByRoom();
}
