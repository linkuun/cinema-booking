package com.cinema.booking.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PayosRefTest {

    @Test
    void of_vaOrderCodeOf_khuHoiDuoc() {
        assertEquals("PAYOS-1790000000123", PayosRef.of(1790000000123L));
        assertEquals(1790000000123L, PayosRef.orderCodeOf(PayosRef.of(1790000000123L)));
    }

    @Test
    void orderCodeOf_tuChoiGiaTriKhongHopLe() {
        assertNull(PayosRef.orderCodeOf(null));
        assertNull(PayosRef.orderCodeOf(""));
        assertNull(PayosRef.orderCodeOf("OLD-123"));
        assertNull(PayosRef.orderCodeOf("PAYOS-"));
        assertNull(PayosRef.orderCodeOf("PAYOS-abc"));
        assertNull(PayosRef.orderCodeOf("PAYOS-0"));
        assertNull(PayosRef.orderCodeOf("PAYOS--5"));
        assertNull(PayosRef.orderCodeOf("LCA4R8QY261003140509")); // mã giao dịch kiểu cũ (không thuộc payOS)
    }
}
