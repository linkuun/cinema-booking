package com.cinema.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
public class DashboardStatsDto {
    private BigDecimal revenueToday;
    private BigDecimal revenueThisMonth;
    private long ticketsSoldToday;
    private long showtimesToday;
    private double averageOccupancyToday; // phần trăm, 0-100
}