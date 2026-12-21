package com.cinema.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class OrderCheckinDto {
    private Integer orderId;
    private String bookingCode;
    private String paymentStatus;
    private String movieTitle;
    private String roomName;
    private String showtimeLabel;
    private List<SeatCheckinDto> seats;
}