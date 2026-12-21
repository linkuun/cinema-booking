package com.cinema.booking.controller;

import com.cinema.booking.config.PayosProperties;
import com.cinema.booking.dto.SeatDto;
import com.cinema.booking.model.*;
import com.cinema.booking.model.enums.*;
import com.cinema.booking.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Controller
@RequestMapping("/booking")
@RequiredArgsConstructor
public class BookingController {

    private final ShowtimeService showtimeService;
    private final SeatService seatService;
    private final OrderService orderService;
    private final UserService userService;
    private final PriceService priceService;
    private final ObjectMapper objectMapper;
    private final PayosProperties payosProperties;

    @Value("${payment.mock.enabled:false}")
    private boolean mockPaymentEnabled;

    @GetMapping("/seats/{showtimeId}")
    public String selectSeats(@PathVariable Integer showtimeId, Model model) {
        Showtime showtime = showtimeService.findById(showtimeId)
                .orElseThrow(() -> new RuntimeException("Suất chiếu không tồn tại!"));

        List<Seat> seats = seatService.findByRoomId(showtime.getRoom().getId());
        Set<Integer> unavailableIds = orderService.getUnavailableSeatIds(showtimeId);

        List<SeatDto> seatDtos = seats.stream()
                .map(seat -> new SeatDto(seat.getId(), seat.getRowLabel(),
                        seat.getColLabel() != null ? seat.getColLabel().intValue() : null,
                        seat.getSeatType().name()))
                .toList();

        String seatDtosJson = toJson(seatDtos);
        String unavailableIdsJson = toJson(unavailableIds);

        DayType dayType = priceService.resolveDayType(showtime.getStartTime().toLocalDate());
        BigDecimal priceNormal = priceService.getPrice(SeatType.NORMAL, dayType);
        BigDecimal priceVip = priceService.getPrice(SeatType.VIP, dayType);
        BigDecimal priceCouple = priceService.getPrice(SeatType.COUPLE, dayType);

        model.addAttribute("seatDtosJson", seatDtosJson.toString());
        model.addAttribute("unavailableIdsJson", unavailableIdsJson.toString());

        model.addAttribute("priceNormal", priceNormal);
        model.addAttribute("priceVip", priceVip);
        model.addAttribute("priceCouple", priceCouple);

        model.addAttribute("showtime", showtime);
        model.addAttribute("screen", showtime.getRoom());
        model.addAttribute("movie", showtime.getMovie());

        return "booking/seats";
    }

    @SneakyThrows
    private String toJson(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    @PostMapping("/confirm")
    public String confirmBooking(@RequestParam Integer showtimeId,
            @RequestParam List<Integer> seatIds,
            Model model) {
        Showtime showtime = showtimeService.findById(showtimeId)
                .orElseThrow(() -> new RuntimeException("Suất chiếu không tồn tại!"));

        List<Seat> selectedSeats = seatService.findByIds(seatIds);
        BigDecimal totalPrice = BigDecimal.ZERO;

        DayType dayType = priceService.resolveDayType(showtime.getStartTime().toLocalDate());

        for (Seat seat : selectedSeats) {
            totalPrice = totalPrice.add(priceService.getPrice(seat.getSeatType(), dayType));
        }

        model.addAttribute("showtime", showtime);
        model.addAttribute("movie", showtime.getMovie());
        model.addAttribute("screen", showtime.getRoom());
        model.addAttribute("selectedSeats", selectedSeats);
        model.addAttribute("seatIds", seatIds);
        model.addAttribute("totalPrice", totalPrice);

        return "booking/confirm";
    }

    /**
     * Bước 2: Tạo order PENDING + giữ ghế, rồi chuyển sang trang thanh toán (QR payOS).
     * Đơn trực tuyến luôn thanh toán qua payOS nên không nhận phương thức từ client.
     */
    @PostMapping("/process")
    public String processBooking(@RequestParam Integer showtimeId,
            @RequestParam List<Integer> seatIds,
            @RequestParam(required = false) String paymentMethod,
            @AuthenticationPrincipal UserDetails userDetails,
            RedirectAttributes redirectAttributes) {
        try {
            User user = userService.findByUsername(userDetails.getUsername())
                    .orElseThrow(() -> new RuntimeException("User không tồn tại!"));

            Order order = orderService.createPendingOrder(user, showtimeId, seatIds, "PAYOS");
            return "redirect:/booking/payment/" + order.getId();
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/booking/seats/" + showtimeId;
        }
    }

    /**
     * Trang thanh toán — mã QR thanh toán + đếm ngược thời gian giữ ghế.
     */
    @GetMapping("/payment/{orderId}")
    public String paymentPage(@PathVariable Integer orderId,
            @AuthenticationPrincipal UserDetails userDetails,
            Model model) {
        Order order = orderService.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Đơn hàng không tồn tại!"));

        // Kiểm tra quyền sở hữu
        if (!order.getCustomer().getEmail().equals(userDetails.getUsername())) {
            throw new RuntimeException("Bạn không có quyền truy cập đơn hàng này!");
        }

        // Nếu đã thanh toán rồi, redirect sang success
        if (order.getPaymentStatus() == OrderStatus.PAID) {
            return "redirect:/booking/success/" + orderId;
        }

        // Nếu đã hủy/hết hạn, chuyển sang trang thông báo hết hạn
        if (order.getPaymentStatus() == OrderStatus.CANCELLED) {
            return "redirect:/booking/expired";
        }

        List<Ticket> tickets = orderService.findTicketsByOrderId(orderId);
        Showtime showtime = null;
        Movie movie = null;
        if (!tickets.isEmpty()) {
            showtime = tickets.get(0).getShowtime();
            movie = showtime.getMovie();
        }

        // Tính thời gian còn lại (giây) — dựa trên createdAt + thời gian chờ thanh toán
        long remainingSeconds = 300; // mặc định 5 phút
        if (order.getCreatedAt() != null) {
            LocalDateTime expiresAt = order.getCreatedAt().plusMinutes(OrderService.PAYMENT_WINDOW_MINUTES);
            remainingSeconds = ChronoUnit.SECONDS.between(LocalDateTime.now(), expiresAt);
            if (remainingSeconds <= 0) {
                // Hết giờ → hủy, chuyển sang trang thông báo hết hạn
                orderService.cancelOrder(orderId);
                return "redirect:/booking/expired";
            }
        }

        model.addAttribute("order", order);
        model.addAttribute("tickets", tickets);
        model.addAttribute("showtime", showtime);
        model.addAttribute("movie", movie);
        model.addAttribute("remainingSeconds", remainingSeconds);
        model.addAttribute("payosConfigured", payosProperties.isConfigured());
        model.addAttribute("mockPaymentEnabled", mockPaymentEnabled);

        return "booking/payment";
    }

    /**
     * Trang thông báo đơn hàng đã hết hạn / đã hủy.
     */
    @GetMapping("/expired")
    public String expiredPage(@RequestParam(required = false) String paid,
            @RequestParam(required = false) Integer orderId,
            @AuthenticationPrincipal UserDetails userDetails,
            Model model) {
        // Khách đã chuyển tiền nhưng đơn hết hạn (UC-15, E5): hiện mã đơn và số tiền để liên hệ rạp hoàn tiền
        if (paid != null && orderId != null) {
            orderService.findById(orderId)
                    .filter(o -> o.getCustomer() != null && o.getCustomer().getEmail().equals(userDetails.getUsername()))
                    .ifPresent(o -> model.addAttribute("order", o));
        }
        return "booking/expired";
    }

    /**
     * Trang đặt vé thành công — hiển thị QR code.
     */
    @GetMapping("/success/{orderId}")
    public String bookingSuccess(@PathVariable Integer orderId,
            @AuthenticationPrincipal UserDetails userDetails,
            Model model) {
        Order order = orderService.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Đơn hàng không tồn tại!"));

        if (order.getCustomer() == null || !order.getCustomer().getEmail().equals(userDetails.getUsername())) {
            throw new RuntimeException("Bạn không có quyền truy cập đơn hàng này!");
        }

        List<Ticket> tickets = orderService.findTicketsByOrderId(orderId);

        model.addAttribute("order", order);
        model.addAttribute("tickets", tickets);
        if (!tickets.isEmpty()) {
            Showtime showtime = tickets.get(0).getShowtime();
            model.addAttribute("showtime", showtime);
            model.addAttribute("movie", showtime.getMovie());
        }
        return "booking/success";
    }

    /**
     * Trang vé điện tử — xem chi tiết vé + mã QR.
     */
    @GetMapping("/ticket/{orderId}")
    public String ticketPage(@PathVariable Integer orderId,
            @AuthenticationPrincipal UserDetails userDetails,
            Model model) {
        Order order = orderService.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Đơn hàng không tồn tại!"));

        if (!order.getCustomer().getEmail().equals(userDetails.getUsername())) {
            throw new RuntimeException("Bạn không có quyền truy cập đơn hàng này!");
        }

        List<Ticket> tickets = orderService.findTicketsByOrderId(orderId);
        Showtime showtime = null;
        Movie movie = null;
        Room room = null;
        if (!tickets.isEmpty()) {
            showtime = tickets.get(0).getShowtime();
            movie = showtime.getMovie();
            room = showtime.getRoom();
        }

        model.addAttribute("order", order);
        model.addAttribute("tickets", tickets);
        model.addAttribute("showtime", showtime);
        model.addAttribute("movie", movie);
        model.addAttribute("room", room);

        return "booking/ticket";
    }

    /**
     * Trang lịch sử đặt vé.
     */
    @GetMapping("/history")
    public String bookingHistory(@AuthenticationPrincipal UserDetails userDetails, Model model) {
        User user = userService.findByUsername(userDetails.getUsername())
                .orElseThrow(() -> new RuntimeException("User không tồn tại!"));

        List<Order> orders = orderService.findByCustomerId(user.getId());
        Map<Integer, List<Ticket>> orderTicketsMap = new LinkedHashMap<>();
        for (Order order : orders) {
            List<Ticket> tickets = orderService.findTicketsByOrderId(order.getId());
            orderTicketsMap.put(order.getId(), tickets);
        }

        model.addAttribute("orders", orders);
        model.addAttribute("orderTicketsMap", orderTicketsMap);
        return "booking/history";
    }
}
