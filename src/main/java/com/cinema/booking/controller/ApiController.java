package com.cinema.booking.controller;

import com.cinema.booking.model.*;
import com.cinema.booking.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ApiController {

    private final OrderService orderService;

    /** Thanh toán giả lập chỉ dùng khi dev chưa có tài khoản payOS. Mặc định TẮT. */
    @Value("${payment.mock.enabled:false}")
    private boolean mockPaymentEnabled;

    @GetMapping("/seats/unavailable/{showtimeId}")
    public ResponseEntity<Set<Integer>> getUnavailableSeats(@PathVariable Integer showtimeId) {
        return ResponseEntity.ok(orderService.getUnavailableSeatIds(showtimeId));
    }

    /**
     * Kiểm tra người đang đăng nhập có đúng là chủ đơn hàng không.
     * Đơn walk-in (do nhân viên tạo, không có customer) luôn bị từ chối ở đây —
     * các API này chỉ dành cho khách hàng tự thao tác trên đơn của chính họ.
     */
    private boolean isOwner(Order order, UserDetails userDetails) {
        return order.getCustomer() != null
                && order.getCustomer().getEmail().equals(userDetails.getUsername());
    }

    /**
     * Xác nhận thanh toán giả lập — CHỈ hoạt động khi payment.mock.enabled=true.
     * Khi dùng payOS thật, endpoint này bị khóa để khách không tự xác nhận đơn mà không trả tiền.
     * Frontend gọi sau khi hiển thị loading spinner 2-3 giây.
     */
    @PostMapping("/bookings/{id}/confirm-payment")
    public ResponseEntity<Map<String, Object>> confirmPayment(@PathVariable Integer id,
            @AuthenticationPrincipal UserDetails userDetails) {
        Map<String, Object> result = new HashMap<>();
        if (!mockPaymentEnabled) {
            result.put("success", false);
            result.put("message", "Thanh toán giả lập đã bị tắt. Vui lòng quét mã QR để thanh toán.");
            return ResponseEntity.status(403).body(result);
        }
        try {
            Order order = orderService.findById(id)
                    .orElseThrow(() -> new RuntimeException("Đơn hàng không tồn tại!"));
            if (!isOwner(order, userDetails)) {
                result.put("success", false);
                result.put("message", "Bạn không có quyền truy cập đơn hàng này!");
                return ResponseEntity.status(403).body(result);
            }

            order = orderService.confirmPayment(id);
            result.put("success", true);
            result.put("orderId", order.getId());
            result.put("message", "Thanh toán thành công!");
            return ResponseEntity.ok(result);
        } catch (RuntimeException e) {
            result.put("success", false);
            result.put("message", e.getMessage());
            return ResponseEntity.badRequest().body(result);
        }
    }

    /**
     * Hủy đơn hàng (khi hết thời gian hoặc người dùng muốn hủy).
     */
    @PostMapping("/bookings/{id}/cancel")
    public ResponseEntity<Map<String, Object>> cancelOrder(@PathVariable Integer id,
            @AuthenticationPrincipal UserDetails userDetails) {
        Map<String, Object> result = new HashMap<>();
        try {
            Order order = orderService.findById(id)
                    .orElseThrow(() -> new RuntimeException("Đơn hàng không tồn tại!"));
            if (!isOwner(order, userDetails)) {
                result.put("success", false);
                result.put("message", "Bạn không có quyền truy cập đơn hàng này!");
                return ResponseEntity.status(403).body(result);
            }

            orderService.cancelOrder(id);
            result.put("success", true);
            result.put("message", "Đã hủy đơn hàng.");
            return ResponseEntity.ok(result);
        } catch (RuntimeException e) {
            result.put("success", false);
            result.put("message", e.getMessage());
            return ResponseEntity.badRequest().body(result);
        }
    }

    /**
     * Lấy chi tiết 1 đơn vé.
     */
    @GetMapping("/bookings/{id}")
    public ResponseEntity<Map<String, Object>> getBookingDetail(@PathVariable Integer id,
            @AuthenticationPrincipal UserDetails userDetails) {
        Map<String, Object> result = new HashMap<>();
        try {
            Order order = orderService.findById(id)
                    .orElseThrow(() -> new RuntimeException("Đơn hàng không tồn tại!"));
            if (!isOwner(order, userDetails)) {
                result.put("success", false);
                result.put("message", "Bạn không có quyền truy cập đơn hàng này!");
                return ResponseEntity.status(403).body(result);
            }

            List<Ticket> tickets = orderService.findTicketsByOrderId(id);

            result.put("orderId", order.getId());
            result.put("bookingCode", order.getBookingCode());
            result.put("status", order.getPaymentStatus().name());
            result.put("totalAmount", order.getTotalAmount());
            result.put("createdAt", order.getCreatedAt().toString());

            List<Map<String, Object>> ticketList = new ArrayList<>();
            for (Ticket t : tickets) {
                Map<String, Object> tm = new HashMap<>();
                tm.put("id", t.getId());
                tm.put("seat", t.getSeat().getRowLabel() + t.getSeat().getColLabel());
                tm.put("seatType", t.getSeat().getSeatType().name());
                tm.put("price", t.getPriceAtPurchase());
                tm.put("status", t.getStatus().name());
                if (t.getShowtime() != null) {
                    tm.put("movieTitle", t.getShowtime().getMovie().getTitle());
                    tm.put("roomName", t.getShowtime().getRoom().getName());
                    tm.put("startTime", t.getShowtime().getStartTime().toString());
                }
                ticketList.add(tm);
            }
            result.put("tickets", ticketList);
            return ResponseEntity.ok(result);
        } catch (RuntimeException e) {
            result.put("success", false);
            result.put("message", e.getMessage());
            return ResponseEntity.badRequest().body(result);
        }
    }
}