package com.cinema.booking.service;

import com.cinema.booking.event.OrderCancelledEvent;
import com.cinema.booking.model.Order;
import com.cinema.booking.model.Payment;
import com.cinema.booking.model.Ticket;
import com.cinema.booking.model.enums.OrderStatus;
import com.cinema.booking.model.enums.PaymentMethod;
import com.cinema.booking.model.enums.PaymentStatus;
import com.cinema.booking.model.enums.TicketStatus;
import com.cinema.booking.repository.OrderRepository;
import com.cinema.booking.repository.PaymentRepository;
import com.cinema.booking.repository.SeatHoldRepository;
import com.cinema.booking.repository.TicketRepository;
import com.cinema.booking.service.PayosService.PayosLink;
import com.cinema.booking.service.PayosService.PayosStatus;
import com.cinema.booking.util.PayosRef;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Nghiệp vụ thanh toán qua payOS (QR chuyển khoản) phía đơn hàng:
 * <ul>
 * <li>{@link #createOrReuseLink}: tạo link/QR cho đơn PENDING (dùng lại nếu đã tạo);</li>
 * <li>{@link #checkStatus}: hỏi payOS khách đã chuyển tiền chưa (polling, không cần webhook);</li>
 * <li>{@link #confirmPaid}: ghi nhận thanh toán thành công, idempotent, dùng chung cho polling và webhook;</li>
 * <li>{@link #onOrderCancelled}: hủy link bên payOS khi đơn bị hủy.</li>
 * </ul>
 *
 * Quy ước: Payment.transactionId = "PAYOS-" + orderCode của lần tạo link hiện tại. orderCode dựa trên
 * thời gian (mili giây) nên duy nhất cho mỗi lần tạo link, kể cả khi cơ sở dữ liệu được tạo lại.
 *
 * Giả định triển khai: chạy MỘT instance (bộ nhớ đệm link và khóa theo đơn nằm trong bộ nhớ). Mọi thay
 * đổi trạng thái đơn đều qua khóa dòng (PESSIMISTIC_WRITE) nên xác nhận thanh toán và hủy đơn luôn tuần tự.
 */
@Service
@Slf4j
public class PayosPaymentService {

    /** Không tạo link mới nếu thời gian thanh toán còn lại ít hơn ngưỡng này (giây). */
    private static final long MIN_REMAINING_SECONDS = 20;

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final TicketRepository ticketRepository;
    private final SeatHoldRepository seatHoldRepository;
    private final PayosService payosService;
    /** Mỗi lần gọi là một transaction độc lập (không bọc ngoài) nên lỗi một bước không kéo theo bước khác. */
    private final TransactionTemplate tx;
    /** Dùng trong listener chạy sau commit: bắt buộc mở transaction mới. */
    private final TransactionTemplate txNew;
    /** Có thể không có bean CacheManager nếu bộ nhớ đệm bị tắt. */
    private final ObjectProvider<CacheManager> cacheManagerProvider;

    /** Link/QR đang hiệu lực của từng đơn, để tải lại trang không tạo link mới. */
    private final Map<Integer, PaymentLinkView> linkCache = new ConcurrentHashMap<>();
    /** Khóa theo đơn: tránh hai tab cùng tạo link cho một đơn. */
    private final Map<Integer, Object> orderLocks = new ConcurrentHashMap<>();
    private final AtomicLong lastOrderCode = new AtomicLong();

    public PayosPaymentService(OrderRepository orderRepository, PaymentRepository paymentRepository,
            TicketRepository ticketRepository, SeatHoldRepository seatHoldRepository,
            PayosService payosService, PlatformTransactionManager txManager,
            ObjectProvider<CacheManager> cacheManagerProvider) {
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.ticketRepository = ticketRepository;
        this.seatHoldRepository = seatHoldRepository;
        this.payosService = payosService;
        this.cacheManagerProvider = cacheManagerProvider;
        this.tx = new TransactionTemplate(txManager);
        this.txNew = new TransactionTemplate(txManager);
        this.txNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // ------------------------------------------------------------------
    // Kiểu dữ liệu
    // ------------------------------------------------------------------

    /**
     * Thông tin hiển thị trên trang thanh toán. paid=true nghĩa là đơn đã thanh toán xong (không có QR).
     * expiresAtEpoch là thời điểm hết hạn của link (Unix giây), trùng hạn giữ ghế.
     */
    public record PaymentLinkView(boolean paid, String qrCode, String checkoutUrl, long amount,
            long expiresAtEpoch, String bookingCode) {
    }

    public enum Outcome {
        /** Thanh toán thành công, đơn chuyển sang PAID. */
        SUCCESS,
        /** Đơn đã được thanh toán từ trước (gọi lặp lại). */
        ALREADY_PAID,
        /** Chưa nhận được tiền, đơn vẫn chờ. */
        NOT_PAID,
        /** Link bị hủy/hết hạn hoặc đơn đã bị hủy: khách cần đặt lại. */
        FAILED,
        /** Không tìm thấy đơn tương ứng mã giao dịch. */
        ORDER_NOT_FOUND,
        /** Số tiền đã trả nhỏ hơn tổng tiền đơn. */
        AMOUNT_MISMATCH,
        /** Khách đã trả tiền nhưng đơn hết hạn và ghế không còn: cần hoàn tiền thủ công. */
        PAID_BUT_EXPIRED
    }

    public record Result(Outcome outcome, Integer orderId, String message) {
        public boolean isPaid() {
            return outcome == Outcome.SUCCESS || outcome == Outcome.ALREADY_PAID;
        }
    }

    /** Ảnh chụp dữ liệu cần thiết của đơn, đọc trong transaction để tránh truy cập lazy ngoài phiên. */
    private record OrderInfo(Integer orderId, String bookingCode, long total, OrderStatus status,
            java.time.LocalDateTime createdAt, Integer customerId, Integer paymentId, String paymentRef,
            PaymentStatus paymentStatus) {
    }

    // ------------------------------------------------------------------
    // 1. Tạo / dùng lại link thanh toán
    // ------------------------------------------------------------------

    /**
     * Tạo link payOS (kèm QR) cho đơn PENDING của người dùng; nếu đã tạo thì dùng lại.
     * Hạn link (expiredAt) đặt đúng bằng hạn giữ ghế nên khách không thể trả tiền sau khi ghế đã nhả.
     *
     * @throws AccessDeniedException nếu đơn không thuộc về người dùng
     * @throws IllegalStateException nếu đơn không tồn tại, không còn chờ thanh toán hoặc đã hết hạn
     * @throws PayosException        nếu payOS lỗi/từ chối (đơn không bị đổi)
     */
    public PaymentLinkView createOrReuseLink(Integer orderId, Integer userId) {
        purgeExpired();
        synchronized (orderLocks.computeIfAbsent(orderId, k -> new Object())) {
            OrderInfo info = loadOwned(orderId, userId);
            if (info.status() == OrderStatus.PAID) {
                return paidView(info);
            }
            if (info.status() != OrderStatus.PENDING) {
                throw new IllegalStateException("Đơn hàng không ở trạng thái chờ thanh toán!");
            }

            long expiresAt = expiresAtEpoch(info);
            if (expiresAt - Instant.now().getEpochSecond() < MIN_REMAINING_SECONDS) {
                throw new IllegalStateException("Đơn hàng đã hết thời gian thanh toán!");
            }

            if (info.paymentId() == null) {
                throw new IllegalStateException("Không tìm thấy bản ghi thanh toán của đơn hàng!");
            }

            PaymentLinkView cached = linkCache.get(orderId);
            if (cached != null) {
                return cached;
            }

            // Có lần tạo link trước (ví dụ sau khi khởi động lại ứng dụng): xử lý nó trước khi tạo mới
            Long previous = PayosRef.orderCodeOf(info.paymentRef());
            if (previous != null) {
                PayosStatus st = payosService.getPaymentStatus(previous); // lỗi mạng: dừng, không tạo thêm link
                if (st.isPaid()) {
                    Result confirmed = confirmPaid(previous, st.amountPaid());
                    if (confirmed.isPaid()) {
                        return paidView(loadOwned(orderId, userId));
                    }
                    throw new IllegalStateException(confirmed.message());
                }
                cancelQuietly(previous, "Tạo lại mã thanh toán");
            }

            long orderCode = nextOrderCode();
            PayosLink link = payosService.createPaymentLink(orderCode, info.total(), info.bookingCode(), expiresAt);

            tx.executeWithoutResult(s -> {
                Payment p = paymentRepository.findById(info.paymentId())
                        .orElseThrow(() -> new IllegalStateException("Không tìm thấy bản ghi thanh toán"));
                p.setMethod(PaymentMethod.PAYOS);
                p.setTransactionId(PayosRef.of(orderCode));
                paymentRepository.save(p);
            });

            PaymentLinkView view = new PaymentLinkView(false, link.qrCode(), link.checkoutUrl(), info.total(),
                    expiresAt, info.bookingCode());
            linkCache.put(orderId, view);
            return view;
        }
    }

    /** Bỏ QR đã lưu của đơn (ví dụ khách hủy trên trang payOS) để lần sau tạo link mới. */
    public void invalidateLink(Integer orderId) {
        linkCache.remove(orderId);
    }

    /** Tìm đơn theo orderCode của payOS (dùng cho trang quay về); không đoán được thì trả rỗng. */
    public java.util.Optional<Integer> findOrderIdByOrderCode(Long orderCode) {
        if (orderCode == null || orderCode <= 0) {
            return java.util.Optional.empty();
        }
        Integer id = tx.execute(s -> paymentRepository.findFirstByTransactionId(PayosRef.of(orderCode))
                .map(p -> p.getOrder().getId()).orElse(null));
        return java.util.Optional.ofNullable(id);
    }

    // ------------------------------------------------------------------
    // 2. Kiểm tra trạng thái (polling)
    // ------------------------------------------------------------------

    /**
     * Hỏi payOS xem khách đã chuyển tiền chưa; nếu rồi thì ghi nhận. Trang thanh toán gọi định kỳ.
     *
     * @throws PayosException khi không hỏi được payOS (trang giữ nguyên trạng thái chờ và thử lại)
     */
    public Result checkStatus(Integer orderId, Integer userId) {
        OrderInfo info = loadOwned(orderId, userId);
        Long code = PayosRef.orderCodeOf(info.paymentRef());

        switch (info.status()) {
            case PAID:
                return new Result(Outcome.ALREADY_PAID, orderId, "Đơn hàng đã được thanh toán.");

            case PENDING:
                if (code == null) {
                    return new Result(Outcome.NOT_PAID, orderId, "Chưa tạo mã thanh toán.");
                }
                PayosStatus st = payosService.getPaymentStatus(code);
                if (st.isPaid()) {
                    return confirmPaid(code, st.amountPaid());
                }
                if ("CANCELLED".equals(st.status()) || "EXPIRED".equals(st.status())) {
                    // Link không còn dùng được: bỏ QR đã lưu để lần "thử lại" tạo link mới
                    linkCache.remove(orderId);
                    return new Result(Outcome.FAILED, orderId, "Mã thanh toán đã hết hạn hoặc bị hủy.");
                }
                return new Result(Outcome.NOT_PAID, orderId, "Đang chờ thanh toán.");

            default:
                // Đơn đã hủy/hết hạn: nếu khách vừa chuyển tiền sát giờ thì phải ghi nhận để hoàn tiền
                if (code != null && info.paymentStatus() != PaymentStatus.SUCCESS) {
                    PayosStatus late = payosService.getPaymentStatus(code);
                    if (late.isPaid()) {
                        return confirmPaid(code, late.amountPaid());
                    }
                }
                if (info.paymentStatus() == PaymentStatus.SUCCESS) {
                    return new Result(Outcome.PAID_BUT_EXPIRED, orderId, lateMessage());
                }
                return new Result(Outcome.FAILED, orderId, "Đơn hàng đã hết hạn hoặc đã bị hủy.");
        }
    }

    // ------------------------------------------------------------------
    // 3. Ghi nhận thanh toán (polling + webhook)
    // ------------------------------------------------------------------

    /**
     * Ghi nhận một khoản thanh toán thành công của link có mã orderCode. Idempotent: gọi lặp lại cho cùng
     * một giao dịch không gây tác dụng phụ. Hàm này KHÔNG mở transaction bao ngoài: mỗi bước ghi dữ liệu
     * tự chạy trong transaction riêng để lỗi khôi phục đơn không làm mất bản ghi "đã nhận tiền".
     *
     * @param amountPaid số tiền payOS báo đã nhận
     */
    public Result confirmPaid(long orderCode, long amountPaid) {
        OrderInfo info = tx.execute(s -> paymentRepository.findFirstByTransactionId(PayosRef.of(orderCode))
                .map(p -> toInfo(p.getOrder(), p)).orElse(null));
        if (info == null) {
            log.warn("payOS: không tìm thấy đơn cho orderCode={}", orderCode);
            return new Result(Outcome.ORDER_NOT_FOUND, null, "Không tìm thấy đơn hàng.");
        }
        Integer orderId = info.orderId();

        if (amountPaid < info.total()) {
            log.error("payOS: số tiền chưa đủ cho đơn {} (đã trả={}, cần={})", info.bookingCode(), amountPaid, info.total());
            return new Result(Outcome.AMOUNT_MISMATCH, orderId, "Số tiền đã chuyển chưa đủ.");
        }

        Result result = tx.execute(s -> applySuccess(orderId));
        if (result == null) {
            // Đơn đã bị hủy (hết hạn) trước khi nhận được kết quả thanh toán
            result = reviveOrRecord(orderId, orderCode);
        }
        if (result.isPaid()) {
            linkCache.remove(orderId);
            orderLocks.remove(orderId);
        }
        if (result.outcome() == Outcome.SUCCESS || result.outcome() == Outcome.PAID_BUT_EXPIRED) {
            evictDashboardCache();
        }
        return result;
    }

    /** Trong transaction: khóa đơn, xác nhận nếu còn PENDING. Trả null nếu đơn đã CANCELLED. */
    private Result applySuccess(Integer orderId) {
        Order order = lockOrder(orderId);
        switch (order.getPaymentStatus()) {
            case PAID:
                return new Result(Outcome.ALREADY_PAID, orderId, "Đơn hàng đã được thanh toán trước đó.");
            case PENDING:
                markPaid(order);
                return new Result(Outcome.SUCCESS, orderId, "Thanh toán thành công.");
            default:
                return null;
        }
    }

    /**
     * Đơn đã hết hạn nhưng tiền đã trả: thử khôi phục vé (nếu ghế còn trống); nếu không được thì ghi nhận
     * "đã nhận tiền" để hoàn tiền thủ công. Mỗi bước chạy trong transaction độc lập.
     */
    private Result reviveOrRecord(Integer orderId, long orderCode) {
        try {
            return tx.execute(s -> revive(orderId, orderCode));
        } catch (Exception e) {
            // Thường do xung đột ghế ở chỉ mục duy nhất của vé: giao dịch khôi phục đã rollback
            log.warn("payOS: không khôi phục được đơn {} ({}), ghi nhận chờ hoàn tiền", orderId, e.getMessage());
            return tx.execute(s -> recordPaidButExpired(lockOrder(orderId), orderCode));
        }
    }

    private Result revive(Integer orderId, long orderCode) {
        Order order = lockOrder(orderId);
        if (order.getPaymentStatus() == OrderStatus.PAID) {
            return new Result(Outcome.ALREADY_PAID, orderId, "Đơn hàng đã được thanh toán trước đó.");
        }
        if (order.getPaymentStatus() == OrderStatus.PENDING) {
            markPaid(order);
            return new Result(Outcome.SUCCESS, orderId, "Thanh toán thành công.");
        }

        List<Ticket> tickets = ticketRepository.findByOrderId(orderId);
        if (tickets.isEmpty()) {
            return recordPaidButExpired(order, orderCode);
        }

        // Ghế còn trống = chưa có vé còn hiệu lực của người khác và không bị người khác giữ chỗ
        Integer showtimeId = tickets.get(0).getShowtime().getId();
        Set<Integer> unavailable = new HashSet<>(ticketRepository.findBookedSeatIdsByShowtimeId(showtimeId));
        unavailable.addAll(seatHoldRepository.findHeldSeatIdsByShowtimeId(showtimeId, java.time.LocalDateTime.now()));
        for (Ticket t : tickets) {
            if (unavailable.contains(t.getSeat().getId())) {
                return recordPaidButExpired(order, orderCode);
            }
        }

        for (Ticket t : tickets) {
            t.setStatus(TicketStatus.UNUSED);
        }
        // flush ngay để xung đột ghế (nếu có) nổ ra tại đây và rollback cả giao dịch khôi phục
        ticketRepository.saveAllAndFlush(tickets);
        markPaid(order);
        log.warn("payOS: đơn {} đã hết hạn nhưng nhận thanh toán hợp lệ — đã khôi phục vé", order.getBookingCode());
        return new Result(Outcome.SUCCESS, orderId, "Thanh toán thành công.");
    }

    /**
     * Khách đã trả tiền nhưng không thể giữ vé: đơn giữ CANCELLED, Payment ghi SUCCESS để đối soát.
     * Idempotent: nếu đã ghi nhận rồi thì không ghi lại.
     */
    private Result recordPaidButExpired(Order order, long orderCode) {
        List<Payment> payments = paymentRepository.findByOrderId(order.getId());
        boolean alreadyRecorded = payments.stream().anyMatch(p -> p.getStatus() == PaymentStatus.SUCCESS);
        if (!alreadyRecorded) {
            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            for (Payment p : payments) {
                p.setMethod(PaymentMethod.PAYOS);
                p.setStatus(PaymentStatus.SUCCESS);
                p.setPaidAt(now);
            }
            paymentRepository.saveAll(payments);
            log.error("CẦN HOÀN TIỀN THỦ CÔNG: đơn {} đã hết hạn và ghế không còn, nhưng payOS đã nhận tiền "
                    + "(orderCode={})", order.getBookingCode(), orderCode);
        }
        return new Result(Outcome.PAID_BUT_EXPIRED, order.getId(), lateMessage());
    }

    // ------------------------------------------------------------------
    // 4. Hủy link khi đơn bị hủy
    // ------------------------------------------------------------------

    /**
     * Sau khi đơn bị hủy (đã commit), hủy link bên payOS để khách không chuyển tiền vào link cũ.
     * Thất bại chỉ ghi log: link vẫn tự hết hạn theo expiredAt.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onOrderCancelled(OrderCancelledEvent event) {
        Integer orderId = event.orderId();
        linkCache.remove(orderId);
        orderLocks.remove(orderId);
        try {
            String ref = txNew.execute(s -> paymentRepository.findByOrderId(orderId).stream()
                    .map(Payment::getTransactionId).filter(r -> r != null && r.startsWith(PayosRef.PREFIX))
                    .findFirst().orElse(null));
            Long code = PayosRef.orderCodeOf(ref);
            if (code != null) {
                cancelQuietly(code, "Đơn hàng đã hủy");
            }
        } catch (Exception e) {
            log.warn("payOS: không hủy được link của đơn {}: {}", orderId, e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Hàm dùng chung
    // ------------------------------------------------------------------

    /** Order → PAID, Payment → SUCCESS, xóa SeatHold của khách trên suất chiếu. Gọi trong transaction. */
    private void markPaid(Order order) {
        order.setPaymentStatus(OrderStatus.PAID);
        order.setPaymentMethod("PAYOS");
        orderRepository.save(order);

        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        List<Payment> payments = paymentRepository.findByOrderId(order.getId());
        for (Payment p : payments) {
            p.setMethod(PaymentMethod.PAYOS);
            p.setStatus(PaymentStatus.SUCCESS);
            p.setPaidAt(now);
        }
        paymentRepository.saveAll(payments);

        List<Ticket> tickets = ticketRepository.findByOrderId(order.getId());
        if (!tickets.isEmpty() && order.getCustomer() != null) {
            seatHoldRepository.deleteByShowtimeIdAndUserId(
                    tickets.get(0).getShowtime().getId(), order.getCustomer().getId());
        }
    }

    private Order lockOrder(Integer orderId) {
        return orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new IllegalStateException("Đơn hàng không tồn tại!"));
    }

    /** Đọc đơn + kiểm tra quyền sở hữu. */
    private OrderInfo loadOwned(Integer orderId, Integer userId) {
        OrderInfo info = tx.execute(s -> orderRepository.findById(orderId).map(o -> {
            List<Payment> payments = paymentRepository.findByOrderId(orderId);
            return toInfo(o, payments.isEmpty() ? null : payments.get(0));
        }).orElse(null));
        if (info == null) {
            throw new IllegalStateException("Đơn hàng không tồn tại!");
        }
        if (info.customerId() == null || !info.customerId().equals(userId)) {
            throw new AccessDeniedException("Bạn không có quyền truy cập đơn hàng này!");
        }
        return info;
    }

    private static OrderInfo toInfo(Order o, Payment p) {
        return new OrderInfo(o.getId(), o.getBookingCode(), o.getTotalAmount().longValue(), o.getPaymentStatus(),
                o.getCreatedAt(), o.getCustomer() == null ? null : o.getCustomer().getId(),
                p == null ? null : p.getId(), p == null ? null : p.getTransactionId(),
                p == null ? null : p.getStatus());
    }

    private static PaymentLinkView paidView(OrderInfo info) {
        return new PaymentLinkView(true, null, null, info.total(), 0, info.bookingCode());
    }

    private static long expiresAtEpoch(OrderInfo info) {
        return info.createdAt().plusMinutes(OrderService.PAYMENT_WINDOW_MINUTES)
                .atZone(ZoneId.systemDefault()).toEpochSecond();
    }

    /** orderCode duy nhất: thời gian (mili giây), luôn tăng dần trong cùng tiến trình. */
    private long nextOrderCode() {
        return lastOrderCode.updateAndGet(prev -> Math.max(prev + 1, System.currentTimeMillis()));
    }

    private void cancelQuietly(long orderCode, String reason) {
        try {
            payosService.cancelPaymentLink(orderCode, reason);
        } catch (Exception e) {
            // Link đã thanh toán/hết hạn/không tồn tại: không ảnh hưởng luồng chính
            log.info("payOS: bỏ qua lỗi khi hủy link {}: {}", orderCode, e.getMessage());
        }
    }

    /** @CacheEvict không áp dụng được cho lời gọi nội bộ, nên xóa cache dashboard thủ công khi doanh thu đổi. */
    private void evictDashboardCache() {
        CacheManager manager = cacheManagerProvider.getIfAvailable();
        Cache cache = manager == null ? null : manager.getCache("dashboardCache");
        if (cache != null) {
            cache.clear();
        }
    }

    private void purgeExpired() {
        long now = Instant.now().getEpochSecond();
        linkCache.values().removeIf(v -> v.expiresAtEpoch() < now);
    }

    private static String lateMessage() {
        return "Đơn hàng đã hết hạn giữ ghế trước khi thanh toán hoàn tất. Vui lòng liên hệ rạp để được hoàn tiền.";
    }
}
