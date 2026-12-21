package com.cinema.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class MovieEndingSoonDto {
    private Integer movieId;
    private String title;
    private long daysRemaining;
}