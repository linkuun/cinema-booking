package com.cinema.booking.controller;

import com.cinema.booking.service.PayosPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Hai địa chỉ trình duyệt khách được payOS chuyển về (returnUrl / cancelUrl khi tạo link).
 *
 * Quan trọng: các trang này KHÔNG ghi nhận thanh toán và không tin tham số trên URL (ai cũng gõ được).
 * Chúng chỉ tìm đơn theo orderCode rồi chuyển khách về trang thanh toán; trang đó tự hỏi trạng thái từ
 * payOS qua máy chủ, và chuyển sang trang thành công khi đã thanh toán.
 */
@Controller
@RequiredArgsConstructor
public class PayosReturnController {

    private final PayosPaymentService paymentService;

    /** Khách quay về sau khi thanh toán (hoặc đóng trang payOS). */
    @GetMapping("/payment/payos-return")
    public String payosReturn(@RequestParam(required = false) Long orderCode) {
        return paymentService.findOrderIdByOrderCode(orderCode)
                .map(orderId -> "redirect:/booking/payment/" + orderId)
                .orElse("redirect:/booking/history");
    }

    /** Khách bấm hủy trên trang payOS: link cũ không dùng được nữa, quay lại để tạo QR mới nếu còn thời gian. */
    @GetMapping("/payment/payos-cancel")
    public String payosCancel(@RequestParam(required = false) Long orderCode, RedirectAttributes redirectAttributes) {
        return paymentService.findOrderIdByOrderCode(orderCode)
                .map(orderId -> {
                    paymentService.invalidateLink(orderId);
                    redirectAttributes.addFlashAttribute("paymentError",
                            "Bạn đã hủy thanh toán. Bạn vẫn có thể thanh toán lại trước khi hết giờ giữ ghế.");
                    return "redirect:/booking/payment/" + orderId;
                })
                .orElse("redirect:/booking/history");
    }
}
