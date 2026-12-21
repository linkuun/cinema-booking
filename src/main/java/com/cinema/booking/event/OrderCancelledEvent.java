package com.cinema.booking.event;

/**
 * Phát ra khi một đơn hàng đã được hủy (khách hủy, hết hạn thanh toán, tiến trình nền dọn đơn).
 * Người nghe xử lý sau khi giao dịch cơ sở dữ liệu đã commit (ví dụ hủy link thanh toán bên payOS).
 */
public record OrderCancelledEvent(Integer orderId) {
}
