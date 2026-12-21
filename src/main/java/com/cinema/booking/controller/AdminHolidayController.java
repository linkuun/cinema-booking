package com.cinema.booking.controller;

import com.cinema.booking.model.Holiday;
import com.cinema.booking.repository.HolidayRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * Quản lý "Ngày Nghỉ" (ngày lễ/ngày đặc biệt do Admin tự cấu hình).
 * Các ngày này quyết định DayType.HOLIDAY khi tính giá vé (xem ma trận giá ở
 * trang "Giá Vé") và khi phân loại khung giờ (xem
 * ShowtimeService#resolveDayType).
 */
@Controller
@RequestMapping("/admin/holidays")
@RequiredArgsConstructor
public class AdminHolidayController {

    private final HolidayRepository holidayRepository;

    @GetMapping
    public String listHolidays(Model model) {
        List<Holiday> holidays = holidayRepository.findAll();
        holidays.sort(Comparator.comparing(Holiday::getHolidayDate));
        model.addAttribute("holidays", holidays);
        return "admin/holidays";
    }

    @PostMapping("/save")
    public String saveHoliday(@RequestParam(required = false) Integer id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate holidayDate,
            @RequestParam String description,
            RedirectAttributes redirectAttributes) {
        try {
            Holiday holiday = id != null ? holidayRepository.findById(id).orElse(new Holiday()) : new Holiday();
            holiday.setHolidayDate(holidayDate);
            holiday.setDescription(description);
            holidayRepository.save(holiday);
            redirectAttributes.addFlashAttribute("success", "Đã lưu ngày nghỉ!");
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            redirectAttributes.addFlashAttribute("error", "Ngày này đã được cấu hình là ngày nghỉ!");
        }
        return "redirect:/admin/holidays";
    }

    @PostMapping("/delete/{id}")
    public String deleteHoliday(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        holidayRepository.deleteById(id);
        redirectAttributes.addFlashAttribute("success", "Đã xóa ngày nghỉ!");
        return "redirect:/admin/holidays";
    }
}
