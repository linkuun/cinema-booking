package com.cinema.booking.util;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PayosWebhookTest {

    private static Map<String, Object> data() {
        Map<String, Object> d = new HashMap<>();
        d.put("orderCode", "123");
        d.put("amount", "3000");
        d.put("description", "VQRIO123");
        d.put("reference", "MA_GIAO_DICH");
        d.put("counterAccountName", null);
        return d;
    }

    private static String sign(Map<String, Object> d, String key) {
        return PayosSigner.hmacSha256Hex(key, PayosSigner.sortedQuery(d));
    }

    @Test
    void verify_chapNhanChuKyDung_keCaVietHoa() {
        String sig = sign(data(), "KEY");
        assertTrue(PayosWebhook.verify(data(), sig, "KEY"));
        assertTrue(PayosWebhook.verify(data(), sig.toUpperCase(), "KEY"));
    }

    @Test
    void verify_tuChoiDuLieuBiSuaHoacSaiKhoa() {
        String sig = sign(data(), "KEY");
        Map<String, Object> tampered = data();
        tampered.put("amount", "1");
        assertFalse(PayosWebhook.verify(tampered, sig, "KEY"));
        assertFalse(PayosWebhook.verify(data(), sig, "OTHER"));
    }

    @Test
    void verify_tuChoiThieuDuLieu() {
        String sig = sign(data(), "KEY");
        assertFalse(PayosWebhook.verify(null, sig, "KEY"));
        assertFalse(PayosWebhook.verify(data(), null, "KEY"));
        assertFalse(PayosWebhook.verify(data(), "", "KEY"));
        assertFalse(PayosWebhook.verify(data(), sig, ""));
        assertFalse(PayosWebhook.verify(data(), sig, null));
    }
}
