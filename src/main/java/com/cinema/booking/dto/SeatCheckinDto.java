package com.cinema.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class SeatCheckinDto {
    private String seatLabel;
    private String status;
    private String checkinTime;
}