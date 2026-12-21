package com.cinema.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
public class MoviePerformanceDto {
    private Integer movieId;
    private String title;
    private Byte movieGroup;
    private BigDecimal totalRevenue;
    private long ticketsSold;
    private double averageOccupancy;
}