package com.cinema.booking.controller;

import com.cinema.booking.model.*;
import com.cinema.booking.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/employee")
@RequiredArgsConstructor
public class EmployeeRestController {

    private final OrderService orderService;
    private final UserService userService;

    static class WalkInRequest {
        public Integer showtimeId;
        public List<Integer> seatIds;
        public String paymentMethod;
    }

    @PostMapping("/orders/walk-in")
    public ResponseEntity<?> createWalkInOrder(@RequestBody WalkInRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        try {
            User staff = userService.findByUsername(userDetails.getUsername())
                    .orElseThrow(() -> new RuntimeException("Staff không tồn tại!"));

            Order order = orderService.createWalkInOrder(staff, request.showtimeId, request.seatIds,
                    request.paymentMethod);
            return ResponseEntity.ok(Map.of("message", "Tạo vé thành công", "orderId", order.getId()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}