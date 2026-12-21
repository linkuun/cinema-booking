package com.cinema.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class SlotTypeOccupancyDto {
    private String slotType;
    private double averageOccupancy;
    private long showtimeCount;
}