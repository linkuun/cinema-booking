package com.cinema.booking.service;

import com.cinema.booking.model.PriceConfig;
import com.cinema.booking.model.enums.DayType;
import com.cinema.booking.model.enums.SeatType;
import com.cinema.booking.repository.HolidayRepository;
import com.cinema.booking.repository.PriceConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * Nơi DUY NHẤT xác định DayType (ngày lễ/cuối tuần/thường) và tra giá vé.
 * Trước đây logic này bị lặp lại (và không đồng nhất) ở OrderService,
 * BookingController và EmployeeController — gộp về đây để tránh lệch giá
 * giữa các trang.
 */
@Service
@RequiredArgsConstructor
public class PriceService {

    private final HolidayRepository holidayRepository;
    private final PriceConfigRepository priceConfigRepository;

    public DayType resolveDayType(LocalDate date) {
        if (holidayRepository.existsByHolidayDate(date)) {
            return DayType.HOLIDAY;
        }
        DayOfWeek dow = date.getDayOfWeek();
        return (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) ? DayType.WEEKEND : DayType.WEEKDAY;
    }

    public BigDecimal getPrice(SeatType seatType, DayType dayType) {
        PriceConfig config = priceConfigRepository
                .findTopBySeatTypeAndDayTypeAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
                        seatType, dayType, java.time.LocalDateTime.now());
        return config != null ? config.getPrice() : BigDecimal.valueOf(100000);
    }
}