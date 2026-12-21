package com.cinema.booking.service;

import com.cinema.booking.config.PayosProperties;
import com.cinema.booking.util.PayosSigner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Giao tiếp với API payOS (https://payos.vn/docs/api/). Lớp này KHÔNG truy cập cơ sở dữ liệu:
 * logic cập nhật đơn hàng nằm ở PaymentService.
 *
 * Các lời gọi dùng (header x-client-id, x-api-key):
 * <ul>
 * <li>POST /v2/payment-requests: tạo link thanh toán (có chữ ký HMAC-SHA256);</li>
 * <li>GET /v2/payment-requests/{orderCode}: lấy trạng thái link;</li>
 * <li>POST /v2/payment-requests/{orderCode}/cancel: hủy link.</li>
 * </ul>
 */
@Service
@Slf4j
public class PayosService {

    /** Mã thành công trong phản hồi của payOS. */
    private static final String SUCCESS_CODE = "00";
    /** Giới hạn độ dài mô tả (nội dung chuyển khoản) payOS cho phép. */
    private static final int MAX_DESCRIPTION_LENGTH = 25;

    private final PayosProperties props;
    private final ObjectMapper objectMapper;
    private final RestClient client;

    public PayosService(PayosProperties props, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(props.getConnectTimeoutSeconds()))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(props.getReadTimeoutSeconds()));

        this.client = RestClient.builder()
                .baseUrl(props.getBaseUrl())
                .requestFactory(factory)
                .build();
    }

    /** Kết quả tạo link: qrCode là chuỗi nội dung QR (để vẽ ngay trên trang), checkoutUrl là trang payOS. */
    public record PayosLink(long orderCode, String paymentLinkId, String checkoutUrl, String qrCode,
            String status) {
    }

    /** Trạng thái hiện tại của link thanh toán. */
    public record PayosStatus(long orderCode, String status, long amount, long amountPaid) {
        /** Chỉ coi là đã thanh toán khi payOS báo PAID và số tiền đã trả đủ. */
        public boolean isPaid() {
            return "PAID".equals(status) && amountPaid >= amount;
        }
    }

    // ------------------------------------------------------------------
    // Tạo link thanh toán
    // ------------------------------------------------------------------

    /**
     * Tạo link thanh toán (kèm QR).
     *
     * @param orderCode      mã đơn phía payOS: số nguyên dương, duy nhất cho mỗi link
     * @param amount         số tiền (VND)
     * @param description    nội dung chuyển khoản (tối đa 25 ký tự; nên ≤ 9 ký tự với tài khoản ngân hàng
     *                       chưa liên kết qua payOS, theo tài liệu)
     * @param expiredAtEpoch thời điểm hết hạn của link, Unix timestamp (giây)
     */
    public PayosLink createPaymentLink(long orderCode, long amount, String description, long expiredAtEpoch) {
        requireConfigured();
        if (orderCode <= 0 || amount <= 0) {
            throw new PayosException("Mã đơn và số tiền phải lớn hơn 0");
        }
        if (description == null || description.isBlank() || description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new PayosException("Nội dung chuyển khoản phải có từ 1 đến " + MAX_DESCRIPTION_LENGTH + " ký tự");
        }

        String signature = PayosSigner.signPaymentRequest(amount, props.getCancelUrl(), description,
                orderCode, props.getReturnUrl(), props.getChecksumKey());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("orderCode", orderCode);
        body.put("amount", amount);
        body.put("description", description);
        body.put("cancelUrl", props.getCancelUrl());
        body.put("returnUrl", props.getReturnUrl());
        body.put("expiredAt", expiredAtEpoch);
        body.put("signature", signature);

        JsonNode data = call(() -> client.post()
                .uri("/v2/payment-requests")
                .headers(h -> {
                    h.set("x-client-id", props.getClientId());
                    h.set("x-api-key", props.getApiKey());
                })
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class), "tạo link thanh toán");

        String qrCode = data.path("qrCode").asText("");
        if (qrCode.isEmpty()) {
            throw new PayosException("payOS không trả về mã QR");
        }
        return new PayosLink(orderCode,
                data.path("paymentLinkId").asText(""),
                data.path("checkoutUrl").asText(""),
                qrCode,
                data.path("status").asText(""));
    }

    // ------------------------------------------------------------------
    // Lấy trạng thái
    // ------------------------------------------------------------------

    /** Hỏi payOS trạng thái link theo mã đơn (dùng để biết khách đã chuyển tiền chưa, không cần webhook). */
    public PayosStatus getPaymentStatus(long orderCode) {
        requireConfigured();
        JsonNode data = call(() -> client.get()
                .uri("/v2/payment-requests/{id}", orderCode)
                .headers(h -> {
                    h.set("x-client-id", props.getClientId());
                    h.set("x-api-key", props.getApiKey());
                })
                .retrieve()
                .body(JsonNode.class), "lấy trạng thái thanh toán");

        return new PayosStatus(orderCode,
                data.path("status").asText(""),
                data.path("amount").asLong(0),
                data.path("amountPaid").asLong(0));
    }

    // ------------------------------------------------------------------
    // Hủy link
    // ------------------------------------------------------------------

    /** Hủy link thanh toán (khi đơn bị hủy hoặc hết hạn) để khách không chuyển tiền vào link cũ. */
    public void cancelPaymentLink(long orderCode, String reason) {
        requireConfigured();
        Map<String, Object> body = new LinkedHashMap<>();
        if (reason != null && !reason.isBlank()) {
            body.put("cancellationReason", reason);
        }
        call(() -> client.post()
                .uri("/v2/payment-requests/{id}/cancel", orderCode)
                .headers(h -> {
                    h.set("x-client-id", props.getClientId());
                    h.set("x-api-key", props.getApiKey());
                })
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class), "hủy link thanh toán");
    }

    // ------------------------------------------------------------------
    // Hàm dùng chung
    // ------------------------------------------------------------------

    private void requireConfigured() {
        if (!props.isConfigured()) {
            throw new PayosException(
                    "Chưa cấu hình payOS (PAYOS_CLIENT_ID / PAYOS_API_KEY / PAYOS_CHECKSUM_KEY).");
        }
    }

    /** Gọi API, kiểm tra mã phản hồi "00" và trả về nút "data". Không ghi khóa vào log. */
    private JsonNode call(java.util.function.Supplier<JsonNode> request, String action) {
        JsonNode root;
        try {
            root = request.get();
        } catch (RestClientResponseException e) {
            // payOS có thể trả HTTP 4xx kèm JSON {code, desc}: cố gắng lấy mã lỗi để báo rõ
            throw parseError(e, action);
        } catch (RestClientException e) {
            log.warn("payOS: lỗi kết nối khi {}: {}", action, e.getMessage());
            throw new PayosException(null, "Không kết nối được payOS khi " + action, e);
        }

        if (root == null) {
            throw new PayosException("payOS không trả dữ liệu khi " + action);
        }
        String code = root.path("code").asText("");
        if (!SUCCESS_CODE.equals(code)) {
            log.warn("payOS: {} thất bại, code={}, desc={}", action, code, root.path("desc").asText(""));
            throw new PayosException(code, "payOS từ chối khi " + action + ": " + root.path("desc").asText(""));
        }
        return root.path("data");
    }

    private PayosException parseError(RestClientResponseException e, String action) {
        String code = null;
        String desc = e.getStatusText();
        try {
            JsonNode node = objectMapper.readTree(e.getResponseBodyAsString());
            code = node.path("code").asText(null);
            desc = node.path("desc").asText(desc);
        } catch (Exception ignored) {
            // phản hồi không phải JSON: dùng mô tả HTTP
        }
        log.warn("payOS: HTTP {} khi {}, code={}, desc={}", e.getStatusCode().value(), action, code, desc);
        return new PayosException(code, "payOS lỗi (" + e.getStatusCode().value() + ") khi " + action + ": " + desc, e);
    }
}
