package com.cinema.booking.service;

import com.cinema.booking.model.Seat;
import com.cinema.booking.repository.SeatRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SeatService {

    private final SeatRepository seatRepository;

    public List<Seat> findByRoomId(Integer roomId) {
        return seatRepository.findByRoomIdOrderByRowLabelAscColLabelAsc(roomId);
    }

    public List<Seat> findByIds(List<Integer> ids) {
        return seatRepository.findByIdIn(ids);
    }

    public void updateSeatTypes(Integer roomId, java.util.List<java.util.Map<String, String>> seatUpdates) {
        List<Seat> seats = seatRepository.findByRoomIdOrderByRowLabelAscColLabelAsc(roomId);
        for (java.util.Map<String, String> update : seatUpdates) {
            Integer seatId = Integer.parseInt(update.get("id"));
            com.cinema.booking.model.enums.SeatType type = com.cinema.booking.model.enums.SeatType
                    .valueOf(update.get("type"));
            seats.stream().filter(s -> s.getId().equals(seatId)).findFirst().ifPresent(s -> s.setSeatType(type));
        }
        seatRepository.saveAll(seats);
    }
}
