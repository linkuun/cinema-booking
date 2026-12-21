package com.cinema.booking.controller;

import com.cinema.booking.dto.OrderCheckinDto;
import com.cinema.booking.dto.SeatCheckinDto;
import com.cinema.booking.model.Order;
import com.cinema.booking.model.Showtime;
import com.cinema.booking.model.Ticket;
import com.cinema.booking.model.User;
import com.cinema.booking.model.enums.OrderStatus;
import com.cinema.booking.model.enums.TicketStatus;
import com.cinema.booking.repository.OrderRepository;
import com.cinema.booking.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/employee/tickets")
@RequiredArgsConstructor
public class EmployeeTicketApiController {

    private final OrderRepository orderRepository;
    private final TicketRepository ticketRepository;
    private final com.cinema.booking.service.AuditLogService auditLogService;
    private final com.cinema.booking.service.UserService userService;

    @GetMapping("/lookup")
    public ResponseEntity<?> lookup(@RequestParam(required = false) String code,
            @RequestParam(required = false) String phone) {
        List<Order> orders = new ArrayList<>();

        if (code != null && !code.isBlank()) {
            orderRepository.findByBookingCode(code.trim().toUpperCase()).ifPresent(orders::add);
        } else if (phone != null && !phone.isBlank()) {
            orders = orderRepository.findByCustomer_PhoneOrderByCreatedAtDesc(phone.trim());
        } else {
            return ResponseEntity.badRequest().body(Map.of("error", "Vui lòng nhập mã đặt vé hoặc số điện thoại"));
        }

        if (orders.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Không tìm thấy đơn vé nào"));
        }

        List<OrderCheckinDto> result = orders.stream().map(this::toDto).toList();
        return ResponseEntity.ok(result);
    }

    @PostMapping("/checkin/{orderId}")
    public ResponseEntity<?> checkinAll(@PathVariable Integer orderId,
            @AuthenticationPrincipal UserDetails userDetails) {
        Order order = orderRepository.findById(orderId).orElse(null);
        if (order == null) {
            return ResponseEntity.status(404).body(Map.of("error", "Không tìm thấy đơn"));
        }
        if (order.getPaymentStatus() != OrderStatus.PAID) {
            return ResponseEntity.badRequest().body(Map.of("error", "Đơn chưa thanh toán, không thể check-in"));
        }

        List<Ticket> tickets = ticketRepository.findByOrderId(orderId);
        if (!tickets.isEmpty() && tickets.get(0).getShowtime().getEndTime().isBefore(LocalDateTime.now())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Suất chiếu đã kết thúc, không thể check-in vé này"));
        }
        User staff = userDetails != null
                ? userService.findByUsername(userDetails.getUsername()).orElse(null)
                : null;
        int checkedInCount = 0;
        for (Ticket t : tickets) {
            if (t.getStatus() == TicketStatus.UNUSED) {
                t.setStatus(TicketStatus.USED);
                t.setCheckinTime(LocalDateTime.now());
                t.setCheckedInByUser(staff); // ghi nhận nhân viên thực hiện (UC-18)
                checkedInCount++;
            }
        }
        ticketRepository.saveAll(tickets);

        if (checkedInCount > 0) {
            auditLogService.logAction(staff, "CHECK_IN", "ORDER", order.getId(),
                    "Check-in " + checkedInCount + " ghế cho mã đơn " + order.getBookingCode());
        }

        return ResponseEntity.ok(toDto(order));
    }

    private OrderCheckinDto toDto(Order order) {
        List<Ticket> tickets = ticketRepository.findByOrderId(order.getId());
        String movieTitle = "";
        String roomName = "";
        String showtimeLabel = "";
        if (!tickets.isEmpty()) {
            Showtime st = tickets.get(0).getShowtime();
            movieTitle = st.getMovie().getTitle();
            roomName = st.getRoom().getName();
            showtimeLabel = st.getStartTime().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        }
        List<SeatCheckinDto> seats = tickets.stream()
                .map(t -> new SeatCheckinDto(
                        t.getSeat().getRowLabel() + t.getSeat().getColLabel(),
                        t.getStatus().name(),
                        t.getCheckinTime() != null
                                ? t.getCheckinTime().format(DateTimeFormatter.ofPattern("HH:mm dd/MM"))
                                : null))
                .toList();
        return new OrderCheckinDto(order.getId(), order.getBookingCode(), order.getPaymentStatus().name(),
                movieTitle, roomName, showtimeLabel, seats);
    }
}