package com.cinema.booking.service;

import com.cinema.booking.model.*;
import com.cinema.booking.model.enums.*;
import com.cinema.booking.repository.*;
import com.cinema.booking.event.OrderCancelledEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class OrderService {

    /**
     * Thời gian giữ ghế và chờ thanh toán (phút). Dùng chung cho: hạn giữ ghế, tiến trình hủy đơn quá hạn
     * (ScheduledTasks) và hạn link thanh toán tại payOS (PayosPaymentService).
     */
    public static final int PAYMENT_WINDOW_MINUTES = 5;

    private final OrderRepository orderRepository;
    private final TicketRepository ticketRepository;
    private final SeatRepository seatRepository;
    private final ShowtimeRepository showtimeRepository;
    private final SeatHoldRepository seatHoldRepository;
    private final PaymentRepository paymentRepository;
    private final AuditLogService auditLogService;
    private final PriceService priceService;
    private final ApplicationEventPublisher eventPublisher;

    public Set<Integer> getUnavailableSeatIds(Integer showtimeId) {
        Set<Integer> unavailable = new HashSet<>();
        unavailable.addAll(ticketRepository.findBookedSeatIdsByShowtimeId(showtimeId));
        unavailable.addAll(seatHoldRepository.findHeldSeatIdsByShowtimeId(showtimeId, LocalDateTime.now()));
        return unavailable;
    }

    /**
     * Bước 1: Tạo đơn hàng ở trạng thái PENDING, giữ ghế 5 phút.
     * Chưa xác nhận thanh toán — chờ người dùng hoàn tất ở trang payment.
     */
    @Transactional
    public Order createPendingOrder(User user, Integer showtimeId, List<Integer> seatIds, String paymentMethod) {
        Showtime showtime = showtimeRepository.findById(showtimeId)
                .orElseThrow(() -> new RuntimeException("Suất chiếu không tồn tại!"));
        ShowtimeService.assertOpenForSale(showtime);

        List<Seat> seats = seatRepository.findByIdIn(seatIds);
        if (seats.size() != seatIds.size()) {
            throw new RuntimeException("Một số ghế không hợp lệ!");
        }

        Set<Integer> unavailable = getUnavailableSeatIds(showtimeId);
        for (Integer seatId : seatIds) {
            if (unavailable.contains(seatId)) {
                throw new RuntimeException("Ghế đã được đặt hoặc đang giữ!");
            }
        }

        // Tạo Order PENDING
        Order order = Order.builder()
                .customer(user)
                .bookingCode(generateBookingCode())
                .totalAmount(BigDecimal.ZERO)
                .paymentStatus(OrderStatus.PENDING)
                .build();
        order = orderRepository.save(order);

        // Tính giá vé
        DayType dayType = priceService.resolveDayType(showtime.getStartTime().toLocalDate());

        BigDecimal totalAmount = BigDecimal.ZERO;
        List<Ticket> tickets = new ArrayList<>();
        for (Seat seat : seats) {
            BigDecimal seatPrice = priceService.getPrice(seat.getSeatType(), dayType);
            totalAmount = totalAmount.add(seatPrice);

            tickets.add(Ticket.builder()
                    .order(order)
                    .showtime(showtime)
                    .seat(seat)
                    .priceAtPurchase(seatPrice)
                    .status(TicketStatus.UNUSED)
                    .qrCode(ticketCode(order, seat))
                    .build());
        }

        order.setTotalAmount(totalAmount);
        orderRepository.save(order);
        try {
            ticketRepository.saveAll(tickets);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new RuntimeException(
                    "Một hoặc nhiều ghế bạn chọn vừa được người khác đặt trước. Vui lòng chọn ghế khác.");
        }

        // Giữ ghế 5 phút
        for (Seat seat : seats) {
            SeatHold hold = SeatHold.builder()
                    .seat(seat)
                    .showtime(showtime)
                    .heldByUser(user)
                    .expiresAt(LocalDateTime.now().plusMinutes(PAYMENT_WINDOW_MINUTES))
                    .status(SeatHoldStatus.PROCESSING_PAYMENT)
                    .build();
            seatHoldRepository.save(hold);
        }

        // Tạo Payment PENDING
        PaymentMethod method;
        try {
            method = PaymentMethod.valueOf(paymentMethod);
        } catch (Exception e) {
            method = PaymentMethod.CARD;
        }

        Payment payment = Payment.builder()
                .order(order)
                .amount(totalAmount)
                .method(method)
                .status(PaymentStatus.PENDING)
                .build();
        paymentRepository.save(payment);

        return order;
    }

    /**
     * Bước 2: Xác nhận thanh toán thành công.
     * Order → PAID, Payment → SUCCESS, xóa SeatHold.
     */
    @Transactional
    public Order confirmPayment(Integer orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Đơn hàng không tồn tại!"));

        if (order.getPaymentStatus() != OrderStatus.PENDING) {
            throw new RuntimeException("Đơn hàng không ở trạng thái chờ thanh toán!");
        }

        // Cập nhật Order → PAID
        order.setPaymentStatus(OrderStatus.PAID);
        orderRepository.save(order);

        // Cập nhật Payment → SUCCESS
        List<Payment> payments = paymentRepository.findByOrderId(orderId);
        for (Payment p : payments) {
            p.setStatus(PaymentStatus.SUCCESS);
            p.setPaidAt(LocalDateTime.now());
            p.setTransactionId("MOCK-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        }
        paymentRepository.saveAll(payments);

        // Xóa SeatHold tương ứng
        List<Ticket> tickets = ticketRepository.findByOrderId(orderId);
        if (!tickets.isEmpty()) {
            Integer showtimeId = tickets.get(0).getShowtime().getId();
            Integer userId = order.getCustomer().getId();
            seatHoldRepository.deleteByShowtimeIdAndUserId(showtimeId, userId);
        }

        return order;
    }

    /**
     * Hủy đơn hàng: Order → CANCELLED, Payment → FAILED, Ticket → CANCELLED, xóa
     * SeatHold.
     */
    @Transactional
    public void cancelOrder(Integer orderId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new RuntimeException("Đơn hàng không tồn tại!"));

        if (order.getPaymentStatus() != OrderStatus.PENDING) {
            throw new RuntimeException("Chỉ có thể hủy đơn hàng đang chờ thanh toán!");
        }

        // Cập nhật Order → CANCELLED
        order.setPaymentStatus(OrderStatus.CANCELLED);
        orderRepository.save(order);

        // Cập nhật Payment → FAILED
        List<Payment> payments = paymentRepository.findByOrderId(orderId);
        for (Payment p : payments) {
            p.setStatus(PaymentStatus.FAILED);
        }
        paymentRepository.saveAll(payments);

        // Cập nhật Tickets → CANCELLED
        List<Ticket> tickets = ticketRepository.findByOrderId(orderId);
        for (Ticket t : tickets) {
            t.setStatus(TicketStatus.CANCELLED);
        }
        ticketRepository.saveAll(tickets);

        // Xóa SeatHold
        if (!tickets.isEmpty()) {
            Integer showtimeId = tickets.get(0).getShowtime().getId();
            Integer userId = order.getCustomer().getId();
            seatHoldRepository.deleteByShowtimeIdAndUserId(showtimeId, userId);
        }

        // Báo cho các bên liên quan (vd: hủy link thanh toán payOS) sau khi giao dịch commit
        eventPublisher.publishEvent(new OrderCancelledEvent(orderId));
    }

    /**
     * Tạo đơn hàng trực tiếp tại quầy (Walk-in), thanh toán và xuất vé ngay lập
     * tức.
     */
    @Transactional
    @CacheEvict(value = "dashboardCache", allEntries = true)
    public Order createWalkInOrder(User staff, Integer showtimeId, List<Integer> seatIds, String paymentMethod) {
        Showtime showtime = showtimeRepository.findById(showtimeId)
                .orElseThrow(() -> new RuntimeException("Suất chiếu không tồn tại!"));
        ShowtimeService.assertOpenForSale(showtime);

        List<Seat> seats = seatRepository.findByIdIn(seatIds);
        if (seats.size() != seatIds.size()) {
            throw new RuntimeException("Một số ghế không hợp lệ!");
        }

        Set<Integer> unavailable = getUnavailableSeatIds(showtimeId);
        for (Integer seatId : seatIds) {
            if (unavailable.contains(seatId)) {
                throw new RuntimeException("Ghế đã được đặt hoặc đang giữ!");
            }
        }

        // Bán tại quầy chỉ nhận tiền mặt hoặc quẹt thẻ (không qua cổng thanh toán)
        PaymentMethod method;
        try {
            method = PaymentMethod.valueOf(paymentMethod);
        } catch (Exception ex) {
            throw new RuntimeException("Phương thức thanh toán không hợp lệ!");
        }
        if (method != PaymentMethod.CASH && method != PaymentMethod.CARD) {
            throw new RuntimeException("Bán tại quầy chỉ hỗ trợ tiền mặt hoặc quẹt thẻ!");
        }

        // Tạo Order đã hoàn tất thanh toán
        Order order = Order.builder()
                .createdByStaff(staff)
                .bookingCode(generateBookingCode())
                .paymentStatus(OrderStatus.PAID)
                .paymentMethod(method.name())
                .build();
        order = orderRepository.save(order);

        BigDecimal totalAmount = BigDecimal.ZERO;
        DayType dayType = priceService.resolveDayType(showtime.getStartTime().toLocalDate());

        // Tạo Ticket
        try {
            for (Seat seat : seats) {
                BigDecimal price = priceService.getPrice(seat.getSeatType(), dayType);
                totalAmount = totalAmount.add(price);

                Ticket ticket = Ticket.builder()
                        .order(order)
                        .showtime(showtime)
                        .seat(seat)
                        .priceAtPurchase(price)
                        .status(TicketStatus.UNUSED)
                        .qrCode(ticketCode(order, seat))
                        .build();
                ticketRepository.save(ticket);
            }
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new RuntimeException("Một hoặc nhiều ghế vừa được đặt trước đó. Vui lòng chọn ghế khác.");
        }

        order.setTotalAmount(totalAmount);
        orderRepository.save(order);

        // Ghi nhận khoản thu để Dashboard tính doanh thu (UC-17): đơn quầy thanh toán ngay nên SUCCESS
        paymentRepository.save(Payment.builder()
                .order(order)
                .amount(totalAmount)
                .method(method)
                .status(PaymentStatus.SUCCESS)
                .paidAt(LocalDateTime.now())
                .build());

        // Xóa giữ chỗ nếu có
        for (Integer seatId : seatIds) {
            seatHoldRepository.deleteByShowtimeIdAndSeatId(showtimeId, seatId);
        }

        auditLogService.logAction(staff, "CREATE_TICKET", "ORDER", order.getId(),
                "Bán vé tại quầy cho mã đơn hàng: " + order.getId());

        return order;
    }

    // === Giữ lại các method cũ ===

    public Optional<Order> findById(Integer id) {
        return orderRepository.findById(id);
    }

    public List<Order> findByCustomerId(Integer userId) {
        return orderRepository.findByCustomerIdOrderByCreatedAtDesc(userId);
    }

    public List<Ticket> findTicketsByOrderId(Integer orderId) {
        return ticketRepository.findByOrderId(orderId);
    }

    private static final String BOOKING_CODE_CHARS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Mã vé duy nhất (BR-30): "<mã đặt vé>-<hàng><cột>", ví dụ LCA4R8QY-A5. Mã đặt vé là duy nhất và mỗi ghế
     * chỉ xuất hiện một lần trong một đơn nên mã vé không trùng. Mã QR in trên vé vẫn mã hóa mã đặt vé.
     */
    private static String ticketCode(Order order, Seat seat) {
        return order.getBookingCode() + "-" + seat.getRowLabel() + seat.getColLabel();
    }

    private String generateBookingCode() {
        String code;
        do {
            StringBuilder sb = new StringBuilder("LC");
            for (int i = 0; i < 6; i++) {
                sb.append(BOOKING_CODE_CHARS.charAt(RANDOM.nextInt(BOOKING_CODE_CHARS.length())));
            }
            code = sb.toString();
        } while (orderRepository.existsByBookingCode(code));
        return code;
    }
}