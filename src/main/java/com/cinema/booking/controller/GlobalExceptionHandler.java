package com.cinema.booking.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

/**
 * Bắt các lỗi chưa được controller nào xử lý riêng, tránh lộ trang lỗi
 * kỹ thuật mặc định của Spring Boot cho người dùng cuối.
 */
@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(DataIntegrityViolationException.class)
    public String handleConflict(DataIntegrityViolationException ex, Model model) {
        log.warn("Xung đột dữ liệu (có thể do đặt trùng ghế): {}", ex.getMessage());
        model.addAttribute("message",
                "Thao tác không thể hoàn tất do xung đột dữ liệu (ví dụ: ghế vừa được người khác đặt). Vui lòng thử lại.");
        return "error";
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public String handleUploadTooLarge(org.springframework.web.multipart.MaxUploadSizeExceededException ex,
            Model model) {
        log.warn("Tệp tải lên vượt giới hạn: {}", ex.getMessage());
        model.addAttribute("message", "Poster tối đa 10 MB");
        return "error";
    }

    @ExceptionHandler(RuntimeException.class)
    public String handleRuntimeException(RuntimeException ex, Model model) {
        log.warn("Lỗi không được xử lý riêng: {}", ex.getMessage());
        model.addAttribute("message", ex.getMessage());
        return "error";
    }

    @ExceptionHandler(Exception.class)
    public String handleException(Exception ex, Model model) {
        log.error("Lỗi không mong muốn: {}", ex.getMessage(), ex);
        model.addAttribute("message", "Rất tiếc, một lỗi hệ thống không mong muốn đã xảy ra. Vui lòng thử lại.");
        return "error";
    }
}