package com.cinema.booking.repository;

import com.cinema.booking.model.TimeSlotConfig;
import com.cinema.booking.model.enums.DayType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TimeSlotConfigRepository extends JpaRepository<TimeSlotConfig, Integer> {
    List<TimeSlotConfig> findByDayType(DayType dayType);
}