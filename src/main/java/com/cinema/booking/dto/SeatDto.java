package com.cinema.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * DTO gửi thông tin ghế xuống trình duyệt dưới dạng JSON (dùng cho sơ đồ
 * chọn ghế). Thay cho việc dựng chuỗi JSON thủ công bằng StringBuilder —
 * dùng Jackson để tự escape ký tự đặc biệt và tránh JSON lỗi cú pháp.
 */
@Data
@AllArgsConstructor
public class SeatDto {
    private Integer id;
    private String seatRow;
    private Integer seatNumber;
    private String seatType;
}