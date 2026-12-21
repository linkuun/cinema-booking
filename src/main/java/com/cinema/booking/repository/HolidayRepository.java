package com.cinema.booking.repository;

import com.cinema.booking.model.Holiday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;

@Repository
public interface HolidayRepository extends JpaRepository<Holiday, Integer> {
    boolean existsByHolidayDate(LocalDate holidayDate);
}
