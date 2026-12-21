package com.cinema.booking.controller;

import com.cinema.booking.config.PayosProperties;
import com.cinema.booking.model.User;
import com.cinema.booking.service.PayosException;
import com.cinema.booking.service.PayosPaymentService;
import com.cinema.booking.service.PayosService;
import com.cinema.booking.service.PayosService.PayosStatus;
import com.cinema.booking.service.PayosPaymentService.PaymentLinkView;
import com.cinema.booking.service.PayosPaymentService.Result;
import com.cinema.booking.service.UserService;
import com.cinema.booking.util.PayosWebhook;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * API cho thanh toán payOS:
 * <ul>
 * <li>{@code POST /api/bookings/{id}/payos-link}: tạo (hoặc lấy lại) QR thanh toán của đơn;</li>
 * <li>{@code GET /api/bookings/{id}/payment-status}: hỏi trạng thái (trang thanh toán gọi định kỳ);</li>
 * <li>{@code POST /api/payment/payos-webhook}: payOS báo kết quả (công khai, xác thực bằng chữ ký).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Slf4j
public class PayosApiController {

    private final PayosPaymentService paymentService;
    private final PayosProperties payosProperties;
    private final PayosService payosService;
    private final UserService userService;
    private final Environment environment;

    // ------------------------------------------------------------------
    // Tạo QR
    // ------------------------------------------------------------------

    @PostMapping("/bookings/{id}/payos-link")
    public ResponseEntity<Map<String, Object>> createLink(@PathVariable Integer id,
            @AuthenticationPrincipal UserDetails userDetails) {
        Map<String, Object> body = new HashMap<>();
        try {
            PaymentLinkView view = paymentService.createOrReuseLink(id, currentUserId(userDetails));
            body.put("success", true);
            body.put("paid", view.paid());
            if (!view.paid()) {
                body.put("qrCode", view.qrCode());
                body.put("checkoutUrl", view.checkoutUrl());
                body.put("amount", view.amount());
                body.put("expiresAt", view.expiresAtEpoch());
                body.put("bookingCode", view.bookingCode());
            }
            return ResponseEntity.ok(body);
        } catch (AccessDeniedException e) {
            return error(403, "Bạn không có quyền truy cập đơn hàng này!");
        } catch (IllegalStateException e) {
            return error(400, e.getMessage());
        } catch (PayosException e) {
            // Chi tiết đã ghi log trong PayosService; không đưa thông tin nội bộ ra trình duyệt
            log.warn("payOS: không tạo được mã thanh toán cho đơn {}: {}", id, e.getMessage());
            return error(502, "Không tạo được mã thanh toán. Vui lòng thử lại sau ít phút.");
        }
    }

    // ------------------------------------------------------------------
    // Hỏi trạng thái
    // ------------------------------------------------------------------

    /**
     * status: PAID (đã thanh toán), PENDING (đang chờ), UNDERPAID (chuyển thiếu tiền), EXPIRED (đơn hết hạn
     * hoặc bị hủy), PAID_BUT_EXPIRED (đã trả tiền nhưng đơn hết hạn: cần hoàn tiền). Khi payOS tạm thời lỗi,
     * trả PENDING kèm transient=true để trang tiếp tục hỏi.
     */
    @GetMapping("/bookings/{id}/payment-status")
    public ResponseEntity<Map<String, Object>> paymentStatus(@PathVariable Integer id,
            @AuthenticationPrincipal UserDetails userDetails) {
        Map<String, Object> body = new HashMap<>();
        try {
            Result result = paymentService.checkStatus(id, currentUserId(userDetails));
            body.put("success", true);
            body.put("status", toStatus(result));
            body.put("message", result.message());
            return ResponseEntity.ok(body);
        } catch (AccessDeniedException e) {
            return error(403, "Bạn không có quyền truy cập đơn hàng này!");
        } catch (IllegalStateException e) {
            return error(400, e.getMessage());
        } catch (PayosException e) {
            log.warn("payOS: tạm thời không hỏi được trạng thái đơn {}: {}", id, e.getMessage());
            body.put("success", true);
            body.put("status", "PENDING");
            body.put("transient", true);
            return ResponseEntity.ok(body);
        }
    }

    private static String toStatus(Result r) {
        switch (r.outcome()) {
            case SUCCESS:
            case ALREADY_PAID:
                return "PAID";
            case AMOUNT_MISMATCH:
                return "UNDERPAID";
            case FAILED:
            case ORDER_NOT_FOUND:
                return "EXPIRED";
            case PAID_BUT_EXPIRED:
                return "PAID_BUT_EXPIRED";
            default:
                return "PENDING";
        }
    }

    // ------------------------------------------------------------------
    // Webhook
    // ------------------------------------------------------------------

    /**
     * payOS gọi vào đây khi có tiền về. Chỉ tin dữ liệu khi chữ ký hợp lệ. Mọi dữ liệu có chữ ký hợp lệ
     * đều được trả 200 (kể cả dữ liệu mẫu payOS gửi lúc xác nhận địa chỉ webhook, hoặc đơn không tồn tại)
     * để payOS không gửi lại vô ích; chỉ lỗi bất ngờ mới trả 500.
     */
    @PostMapping("/payment/payos-webhook")
    public ResponseEntity<Map<String, Object>> webhook(@RequestBody JsonNode payload) {
        JsonNode data = payload.path("data");
        String signature = payload.path("signature").asText("");
        if (!data.isObject() || signature.isEmpty()) {
            return error(400, "Dữ liệu webhook không hợp lệ");
        }
        if (!PayosWebhook.verify(flatten(data), signature, payosProperties.getChecksumKey())) {
            log.warn("payOS webhook: chữ ký không hợp lệ, bỏ qua (orderCode={})", data.path("orderCode").asText(""));
            return error(401, "Chữ ký không hợp lệ");
        }

        try {
            boolean paid = payload.path("success").asBoolean(false) && "00".equals(data.path("code").asText(""));
            if (paid) {
                long orderCode = data.path("orderCode").asLong(0);
                if (paymentService.findOrderIdByOrderCode(orderCode).isEmpty()) {
                    // Không phải giao dịch của hệ thống (ví dụ dữ liệu mẫu payOS gửi khi xác nhận địa chỉ webhook)
                    log.info("payOS webhook: orderCode={} không thuộc hệ thống, bỏ qua", orderCode);
                } else {
                    // Không tin riêng chữ ký: hỏi lại payOS xem link đã thanh toán thật chưa, và lấy số tiền từ đó
                    PayosStatus actual = payosService.getPaymentStatus(orderCode);
                    if (actual.isPaid()) {
                        Result result = paymentService.confirmPaid(orderCode, actual.amountPaid());
                        log.info("payOS webhook: orderCode={} -> {}", orderCode, result.outcome());
                    } else {
                        log.warn("payOS webhook: orderCode={} báo đã thanh toán nhưng payOS trả trạng thái {}",
                                orderCode, actual.status());
                    }
                }
            }
            Map<String, Object> ok = new HashMap<>();
            ok.put("success", true);
            return ResponseEntity.ok(ok);
        } catch (Exception e) {
            log.error("payOS webhook: lỗi khi xử lý", e);
            return error(500, "Lỗi xử lý webhook");
        }
    }

    /** Chuyển các trường của "data" về dạng chuỗi/null để tính chữ ký (null thành rỗng, giống SDK payOS). */
    private static Map<String, Object> flatten(JsonNode data) {
        Map<String, Object> fields = new TreeMap<>();
        data.fields().forEachRemaining(e -> {
            JsonNode v = e.getValue();
            fields.put(e.getKey(), v.isNull() ? null : (v.isValueNode() ? v.asText() : v.toString()));
        });
        return fields;
    }

    // ------------------------------------------------------------------
    // Lỗi không mong đợi
    // ------------------------------------------------------------------

    /**
     * Mọi lỗi chưa được xử lý ở các endpoint trên trả về JSON (không phải trang lỗi HTML của
     * GlobalExceptionHandler, vốn trả HTTP 200 nên JavaScript không nhận ra lỗi). Chi tiết lỗi kỹ thuật
     * chỉ đưa vào phản hồi ở profile "dev"; nhật ký máy chủ luôn có đầy đủ.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception e) {
        log.error("payOS API: lỗi không mong đợi", e);
        Map<String, Object> body = new HashMap<>();
        body.put("success", false);
        body.put("message", "Lỗi hệ thống. Vui lòng thử lại.");
        if (environment.acceptsProfiles(Profiles.of("dev"))) {
            body.put("detail", e.getClass().getName() + ": " + e.getMessage());
        }
        return ResponseEntity.status(500).body(body);
    }

    // ------------------------------------------------------------------

    private Integer currentUserId(UserDetails userDetails) {
        return userService.findByUsername(userDetails.getUsername())
                .map(User::getId)
                .orElseThrow(() -> new AccessDeniedException("Không xác định được người dùng"));
    }

    private static ResponseEntity<Map<String, Object>> error(int status, String message) {
        Map<String, Object> body = new HashMap<>();
        body.put("success", false);
        body.put("message", message);
        return ResponseEntity.status(status).body(body);
    }
}
