package com.cinema.booking.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tạo chữ ký payOS (HMAC-SHA256, kết quả hex chữ thường).
 *
 * Theo tài liệu payOS: dữ liệu ký có dạng key1=value1&key2=value2..., các khóa sắp xếp theo thứ tự
 * alphabet, KHÔNG mã hóa URL các giá trị. Lớp thuần Java, không phụ thuộc Spring để kiểm thử độc lập.
 */
public final class PayosSigner {

    private PayosSigner() {
    }

    /**
     * Chuỗi dữ liệu để ký: các cặp key=value nối bằng '&', khóa sắp xếp tăng dần theo alphabet.
     * Giá trị null được xem là chuỗi rỗng (cùng quy ước với SDK chính thức của payOS).
     */
    public static String sortedQuery(Map<String, ?> fields) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, ?> e : new TreeMap<String, Object>(fields).entrySet()) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            Object v = e.getValue();
            sb.append(e.getKey()).append('=').append(v == null ? "" : v.toString());
        }
        return sb.toString();
    }

    /**
     * Chữ ký của yêu cầu tạo link thanh toán: ký trên đúng 5 trường
     * amount, cancelUrl, description, orderCode, returnUrl.
     */
    public static String signPaymentRequest(long amount, String cancelUrl, String description,
            long orderCode, String returnUrl, String checksumKey) {
        Map<String, Object> fields = new TreeMap<>();
        fields.put("amount", amount);
        fields.put("cancelUrl", cancelUrl);
        fields.put("description", description);
        fields.put("orderCode", orderCode);
        fields.put("returnUrl", returnUrl);
        return hmacSha256Hex(checksumKey, sortedQuery(fields));
    }

    public static String hmacSha256Hex(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Không thể tính HMAC-SHA256", e);
        }
    }
}
