package com.cinema.booking.controller;

import com.cinema.booking.model.PriceConfig;
import com.cinema.booking.model.TimeSlotConfig;
import com.cinema.booking.model.enums.DayType;
import com.cinema.booking.model.enums.SeatType;
import com.cinema.booking.model.enums.SlotType;
import com.cinema.booking.repository.PriceConfigRepository;
import com.cinema.booking.repository.TimeSlotConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin/prices")
@RequiredArgsConstructor
public class AdminPriceController {

    private final PriceConfigRepository priceConfigRepository;
    private final TimeSlotConfigRepository timeSlotConfigRepository;

    @GetMapping
    public String managePrices(Model model) {
        // Lấy đúng giá MỚI NHẤT của từng tổ hợp ghế+ngày (không dùng findAll() rồi
        // suy đoán qua thứ tự trả về — lấy trực tiếp bản ghi effective_from mới nhất).
        Map<SeatType, Map<DayType, PriceConfig>> priceMatrix = new HashMap<>();
        for (SeatType st : SeatType.values()) {
            Map<DayType, PriceConfig> row = new HashMap<>();
            for (DayType dt : DayType.values()) {
                PriceConfig latest = priceConfigRepository
                        .findTopBySeatTypeAndDayTypeAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
                                st, dt, java.time.LocalDateTime.now());
                if (latest != null)
                    row.put(dt, latest);
            }
            priceMatrix.put(st, row);
        }

        model.addAttribute("priceMatrix", priceMatrix);
        model.addAttribute("seatTypes", SeatType.values());
        model.addAttribute("dayTypes", DayType.values());
        model.addAttribute("timeSlots", timeSlotConfigRepository.findAll());

        return "admin/prices";
    }

    @PostMapping("/save")
    public String savePrice(@RequestParam SeatType seatType,
            @RequestParam DayType dayType,
            @RequestParam BigDecimal price,
            RedirectAttributes redirectAttributes) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            redirectAttributes.addFlashAttribute("error", "Giá vé phải lớn hơn 0.");
            return "redirect:/admin/prices";
        }
        // Luôn tạo dòng MỚI (giữ lại lịch sử giá cũ) thay vì ghi đè bản ghi hiện có.
        PriceConfig priceConfig = PriceConfig.builder()
                .seatType(seatType)
                .dayType(dayType)
                .price(price)
                .effectiveFrom(LocalDateTime.now())
                .build();
        priceConfigRepository.save(priceConfig);

        redirectAttributes.addFlashAttribute("success", "Đã cập nhật giá thành công!");
        return "redirect:/admin/prices";
    }

    @PostMapping("/inline-update")
    @ResponseBody
    public ResponseEntity<?> inlineUpdatePrice(@RequestParam SeatType seatType,
            @RequestParam DayType dayType,
            @RequestParam BigDecimal price) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Giá vé phải lớn hơn 0."));
        }
        PriceConfig priceConfig = PriceConfig.builder()
                .seatType(seatType)
                .dayType(dayType)
                .price(price)
                .effectiveFrom(LocalDateTime.now())
                .build();
        priceConfigRepository.save(priceConfig);
        return ResponseEntity.ok(Map.of("success", true));
    }

    // --- TimeSlot Config Management ---
    @PostMapping("/timeslots/save")
    public String saveTimeSlot(@RequestParam(required = false) Integer id,
            @RequestParam DayType dayType,
            @RequestParam SlotType slotType,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime startTime,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime endTime,
            RedirectAttributes redirectAttributes) {
        if (!startTime.isBefore(endTime)) {
            redirectAttributes.addFlashAttribute("error", "Giờ bắt đầu phải trước giờ kết thúc.");
            return "redirect:/admin/prices";
        }

        // Khung giờ chỉ có hai loại ngày: ngày thường và cuối tuần (ngày lễ dùng khung giờ cuối tuần).
        if (dayType != DayType.WEEKDAY && dayType != DayType.WEEKEND) {
            redirectAttributes.addFlashAttribute("error", "Loại ngày chỉ có thể là ngày thường hoặc cuối tuần.");
            return "redirect:/admin/prices";
        }

        // Mỗi loại ngày chỉ có một khoảng cho mỗi loại khung giờ (bỏ qua chính nó nếu đang sửa).
        boolean duplicateSlotType = timeSlotConfigRepository.findByDayType(dayType).stream()
                .filter(s -> id == null || !s.getId().equals(id))
                .anyMatch(s -> s.getSlotType() == slotType);
        if (duplicateSlotType) {
            redirectAttributes.addFlashAttribute("error",
                    "Loại ngày này đã có khung giờ cùng loại. Vui lòng sửa khung giờ hiện có.");
            return "redirect:/admin/prices";
        }

        // Chặn trùng/chồng lấn khung giờ trong cùng 1 loại ngày (bỏ qua chính nó nếu
        // đang sửa).
        boolean overlaps = timeSlotConfigRepository.findByDayType(dayType).stream()
                .filter(s -> id == null || !s.getId().equals(id))
                .anyMatch(s -> startTime.isBefore(s.getEndTime()) && s.getStartTime().isBefore(endTime));
        if (overlaps) {
            redirectAttributes.addFlashAttribute("error",
                    "Khung giờ này chồng lấn với 1 cấu hình khác đã có cho cùng loại ngày. Vui lòng chọn khung giờ khác hoặc xoá cấu hình cũ trước.");
            return "redirect:/admin/prices";
        }

        TimeSlotConfig slot = id != null ? timeSlotConfigRepository.findById(id).orElse(new TimeSlotConfig())
                : new TimeSlotConfig();
        slot.setDayType(dayType);
        slot.setSlotType(slotType);
        slot.setStartTime(startTime);
        slot.setEndTime(endTime);
        timeSlotConfigRepository.save(slot);
        redirectAttributes.addFlashAttribute("success", "Đã lưu cấu hình phụ phí giờ!");
        return "redirect:/admin/prices";
    }

    @PostMapping("/timeslots/delete/{id}")
    public String deleteTimeSlot(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        timeSlotConfigRepository.deleteById(id);
        redirectAttributes.addFlashAttribute("success", "Đã xóa cấu hình giờ!");
        return "redirect:/admin/prices";
    }
}