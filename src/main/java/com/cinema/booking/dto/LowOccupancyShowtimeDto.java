package com.cinema.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class LowOccupancyShowtimeDto {
    private String movieTitle;
    private String roomName;
    private LocalDateTime startTime;
    private double occupancyRate;
}