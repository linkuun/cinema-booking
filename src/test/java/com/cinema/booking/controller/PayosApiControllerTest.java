package com.cinema.booking.controller;

import com.cinema.booking.config.PayosProperties;
import com.cinema.booking.service.PayosPaymentService;
import com.cinema.booking.service.PayosService;
import com.cinema.booking.service.UserService;
import com.cinema.booking.util.PayosSigner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/** UC-15 E7: webhook không xác thực được bị từ chối; hợp lệ nhưng không thuộc hệ thống thì bỏ qua. */
@ExtendWith(MockitoExtension.class)
class PayosApiControllerTest {

    private static final String KEY = "TEST_CHECKSUM_KEY";
    private final ObjectMapper mapper = new ObjectMapper();

    @Mock
    private PayosPaymentService paymentService;
    @Mock
    private PayosService payosService;
    @Mock
    private UserService userService;
    @Mock
    private Environment environment;

    private PayosApiController controller;

    @BeforeEach
    void setUp() {
        PayosProperties props = new PayosProperties();
        props.setChecksumKey(KEY);
        controller = new PayosApiController(paymentService, props, payosService, userService, environment);
    }

    private JsonNode payload(String signature) throws Exception {
        String json = "{\"success\":true,\"signature\":\"" + signature + "\","
                + "\"data\":{\"orderCode\":123,\"amount\":3000,\"code\":\"00\"}}";
        return mapper.readTree(json);
    }

    private static String validSignature() {
        Map<String, Object> fields = new TreeMap<>();
        fields.put("orderCode", "123");
        fields.put("amount", "3000");
        fields.put("code", "00");
        return PayosSigner.hmacSha256Hex(KEY, PayosSigner.sortedQuery(fields));
    }

    @Test
    void webhook_chuKyKhongHopLe_tuChoiVaKhongDoiDuLieu() throws Exception {
        ResponseEntity<Map<String, Object>> response = controller.webhook(payload("chu-ky-sai"));

        assertEquals(401, response.getStatusCode().value());
        verifyNoInteractions(paymentService, payosService);
    }

    @Test
    void webhook_thieuChuKy_tuChoi() throws Exception {
        ResponseEntity<Map<String, Object>> response = controller.webhook(payload(""));

        assertEquals(400, response.getStatusCode().value());
        verifyNoInteractions(paymentService, payosService);
    }

    @Test
    void webhook_hopLeNhungKhongThuocHeThong_boQua() throws Exception {
        when(paymentService.findOrderIdByOrderCode(123L)).thenReturn(Optional.empty());

        ResponseEntity<Map<String, Object>> response = controller.webhook(payload(validSignature()));

        assertEquals(200, response.getStatusCode().value());
        verify(paymentService, never()).confirmPaid(anyLong(), anyLong());
        verifyNoInteractions(payosService);
    }
}
