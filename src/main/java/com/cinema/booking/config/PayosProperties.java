package com.cinema.booking.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Cấu hình kết nối cổng thanh toán payOS (prefix "payos" trong application.properties).
 *
 * clientId, apiKey, checksumKey lấy từ "Kênh thanh toán" trên my.payos.vn. Đây là thông tin bí mật:
 * KHÔNG ghi trực tiếp vào file được commit, hãy truyền qua biến môi trường
 * PAYOS_CLIENT_ID, PAYOS_API_KEY, PAYOS_CHECKSUM_KEY.
 *
 * LƯU Ý: payOS không có môi trường test riêng — mọi giao dịch là tiền thật.
 */
@Component
@ConfigurationProperties(prefix = "payos")
@Getter
@Setter
public class PayosProperties {

    private String clientId = "";
    private String apiKey = "";
    private String checksumKey = "";

    /** Địa chỉ API của payOS (không có dấu "/" ở cuối). */
    private String baseUrl = "https://api-merchant.payos.vn";

    /** Địa chỉ trình duyệt khách được chuyển về sau khi thanh toán (xem PaymentController ở phần 3). */
    private String returnUrl = "http://localhost:8083/payment/payos-return";

    /** Địa chỉ trình duyệt khách được chuyển về khi bấm hủy trên trang payOS. */
    private String cancelUrl = "http://localhost:8083/payment/payos-cancel";

    /** Thời gian chờ kết nối tới payOS (giây). */
    private int connectTimeoutSeconds = 5;

    /** Thời gian chờ phản hồi từ payOS (giây). */
    private int readTimeoutSeconds = 10;

    public boolean isConfigured() {
        return notBlank(clientId) && notBlank(apiKey) && notBlank(checksumKey);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
