package com.cinema.booking.controller;

import com.cinema.booking.dto.MenuItem;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

@ControllerAdvice(assignableTypes = {
        com.cinema.booking.controller.AdminController.class,
        com.cinema.booking.controller.AdminPriceController.class,
        com.cinema.booking.controller.AdminHolidayController.class,
        com.cinema.booking.controller.EmployeeController.class
})
public class LayoutAdvice {

    @ModelAttribute("menuItems")
    public List<MenuItem> getMenuItems(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri.startsWith("/admin")) {
            return List.of(
                    new MenuItem("/admin/dashboard", "Dashboard", "bi bi-speedometer2"),
                    new MenuItem("/admin/movies", "Quản lý Phim", "bi bi-film"),
                    new MenuItem("/admin/showtimes", "Lịch Chiếu", "bi bi-calendar3"),
                    new MenuItem("/admin/prices", "Giá Vé", "bi bi-cash-coin"),
                    new MenuItem("/admin/holidays", "Ngày Nghỉ", "bi bi-sun"),
                    new MenuItem("/admin/employees", "Quản lý tài khoản", "bi bi-people"),
                    new MenuItem("/admin/auditlogs", "Nhật ký", "bi bi-journal-text"));
        } else if (uri.startsWith("/employee")) {
            // Soát vé nằm ngay trên trang Bán vé nên chỉ cần một mục menu
            return List.of(
                    new MenuItem("/employee/sell-ticket", "Bán Vé / Soát Vé", "bi bi-ticket-perforated"));
        }
        return List.of();
    }

    @ModelAttribute("currentUri")
    public String currentUri(HttpServletRequest request) {
        return request.getRequestURI();
    }
}