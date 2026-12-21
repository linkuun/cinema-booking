package com.cinema.booking.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * Kiểm tra chữ ký webhook payOS. Theo tài liệu payOS: chữ ký = HMAC-SHA256(checksumKey, dữ liệu) với dữ
 * liệu là các trường của đối tượng "data" sắp xếp theo alphabet, dạng key=value nối bằng '&'
 * (null thành chuỗi rỗng). Lớp thuần Java để kiểm thử độc lập.
 */
public final class PayosWebhook {

    private PayosWebhook() {
    }

    /**
     * @param data        các trường của đối tượng "data" trong webhook (đã chuyển giá trị về dạng chuỗi/null)
     * @param signature   trường "signature" nhận được
     * @param checksumKey khóa checksum của kênh thanh toán
     */
    public static boolean verify(Map<String, ?> data, String signature, String checksumKey) {
        if (data == null || signature == null || signature.isEmpty()
                || checksumKey == null || checksumKey.isEmpty()) {
            return false;
        }
        String expected = PayosSigner.hmacSha256Hex(checksumKey, PayosSigner.sortedQuery(data));
        // So sánh thời gian hằng số để tránh rò rỉ qua thời gian phản hồi
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                signature.toLowerCase().getBytes(StandardCharsets.US_ASCII));
    }
}
