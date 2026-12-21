package com.cinema.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class RoomOccupancyDto {
    private String roomName;
    private double averageOccupancy;
    private long showtimeCount;
}