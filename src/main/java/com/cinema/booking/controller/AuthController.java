package com.cinema.booking.controller;

import com.cinema.booking.dto.RegisterRequest;
import com.cinema.booking.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;

    @GetMapping("/login")
    public String loginPage(@RequestParam(name = "error", required = false) String error,
            @RequestParam(name = "logout", required = false) String logout,
            Model model) {
        if (error != null)
            model.addAttribute("error", "Sai tên đăng nhập hoặc mật khẩu!");
        if (logout != null)
            model.addAttribute("message", "Đã đăng xuất thành công!");
        return "auth/login";
    }

    @GetMapping("/register")
    public String registerPage() {
        return "auth/register";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute RegisterRequest form,
            BindingResult bindingResult,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            String firstError = bindingResult.getAllErrors().get(0).getDefaultMessage();
            redirectAttributes.addFlashAttribute("error", firstError);
            form.setPassword(null); // không gửi lại mật khẩu về trình duyệt
            redirectAttributes.addFlashAttribute("form", form);
            return "redirect:/register";
        }
        try {
            userService.register(form.getEmail(), form.getPassword(), form.getFullName(), form.getPhone());
            redirectAttributes.addFlashAttribute("success", "Đăng ký thành công! Vui lòng đăng nhập.");
            return "redirect:/login";
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            form.setPassword(null);
            redirectAttributes.addFlashAttribute("form", form);
            return "redirect:/register";
        }
    }
}
