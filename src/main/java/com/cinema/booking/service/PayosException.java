package com.cinema.booking.service;

/**
 * Lỗi khi gọi API payOS: chưa cấu hình, lỗi mạng/HTTP, hoặc payOS trả mã khác "00".
 * {@link #getCode()} là mã lỗi payOS (nếu có), null với lỗi phía hệ thống mình.
 */
public class PayosException extends RuntimeException {

    private final String code;

    public PayosException(String message) {
        this(null, message, null);
    }

    public PayosException(String code, String message) {
        this(code, message, null);
    }

    public PayosException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
