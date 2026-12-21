package com.cinema.booking.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class PayosSignerTest {

    @Test
    void hmacSha256_khopVectorChuanRfc4231() {
        byte[] key = new byte[20];
        Arrays.fill(key, (byte) 0x0b);
        assertEquals("b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7",
                PayosSigner.hmacSha256Hex(new String(key, StandardCharsets.ISO_8859_1), "Hi There"));
    }

    @Test
    void sortedQuery_sapXepAlphabet_nullThanhRong_khongMaHoa() {
        Map<String, Object> f = new HashMap<>();
        f.put("returnUrl", "http://localhost:8083/payment/payos-return?a=1&b=2");
        f.put("amount", 4000L);
        f.put("description", "LCA4R8QY");
        f.put("empty", null);
        f.put("orderCode", 123L);
        assertEquals("amount=4000&description=LCA4R8QY&empty=&orderCode=123"
                + "&returnUrl=http://localhost:8083/payment/payos-return?a=1&b=2",
                PayosSigner.sortedQuery(f));
    }

    @Test
    void signPaymentRequest_kyTrenDungNamTruongTheoThuTuAlphabet() {
        String expectedData = "amount=3000&cancelUrl=https://x.vn/cancel&description=VQRIO123"
                + "&orderCode=123&returnUrl=https://x.vn/return";
        assertEquals(PayosSigner.hmacSha256Hex("KEY", expectedData),
                PayosSigner.signPaymentRequest(3000, "https://x.vn/cancel", "VQRIO123", 123,
                        "https://x.vn/return", "KEY"));
    }

    @Test
    void signPaymentRequest_thayDoiKhiDuLieuHoacKhoaDoi() {
        String base = PayosSigner.signPaymentRequest(3000, "c", "d", 1, "r", "KEY");
        assertNotEquals(base, PayosSigner.signPaymentRequest(3001, "c", "d", 1, "r", "KEY"));
        assertNotEquals(base, PayosSigner.signPaymentRequest(3000, "c", "d", 2, "r", "KEY"));
        assertNotEquals(base, PayosSigner.signPaymentRequest(3000, "c", "d", 1, "r", "OTHER"));
    }
}
