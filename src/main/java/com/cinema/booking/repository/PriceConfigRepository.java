package com.cinema.booking.repository;

import com.cinema.booking.model.PriceConfig;
import com.cinema.booking.model.enums.DayType;
import com.cinema.booking.model.enums.SeatType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PriceConfigRepository extends JpaRepository<PriceConfig, Integer> {
    PriceConfig findTopBySeatTypeAndDayTypeOrderByEffectiveFromDesc(SeatType seatType, DayType dayType);

    PriceConfig findTopBySeatTypeAndDayTypeAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
            SeatType seatType, DayType dayType, java.time.LocalDateTime now);

    List<PriceConfig> findBySeatType(SeatType seatType);

    Optional<PriceConfig> findBySeatTypeAndDayType(SeatType seatType, DayType dayType);
}
