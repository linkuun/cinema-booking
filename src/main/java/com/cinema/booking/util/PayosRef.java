package com.cinema.booking.util;

/**
 * Quy ước lưu mã giao dịch payOS trong Payment.transactionId: "PAYOS-" + orderCode.
 * Lớp thuần Java để kiểm thử độc lập.
 */
public final class PayosRef {

    public static final String PREFIX = "PAYOS-";

    private PayosRef() {
    }

    /** Chuỗi lưu vào Payment.transactionId cho một orderCode. */
    public static String of(long orderCode) {
        return PREFIX + orderCode;
    }

    /** Đọc orderCode từ Payment.transactionId; null nếu chưa có link hoặc định dạng khác. */
    public static Long orderCodeOf(String ref) {
        if (ref == null || !ref.startsWith(PREFIX)) {
            return null;
        }
        try {
            long code = Long.parseLong(ref.substring(PREFIX.length()));
            return code > 0 ? code : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
