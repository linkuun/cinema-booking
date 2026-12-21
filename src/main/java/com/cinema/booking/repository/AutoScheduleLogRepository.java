package com.cinema.booking.repository;

import com.cinema.booking.model.AutoScheduleLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AutoScheduleLogRepository extends JpaRepository<AutoScheduleLog, Integer> {
    java.util.List<AutoScheduleLog> findByRunDateOrderByIdDesc(java.time.LocalDate runDate);
}
