package com.cinema.booking.service;

import com.cinema.booking.model.User;
import com.cinema.booking.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** UC-01, UC-04: SĐT không bắt buộc (lưu NULL) và không được trùng với tài khoản khác (BR-03). */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @InjectMocks
    private UserService userService;

    private static User user(int id, String email, String phone) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setPhone(phone);
        u.setFullName("Người dùng " + id);
        return u;
    }

    @Test
    void register_soDienThoaiTrong_luuNull() {
        when(userRepository.findByEmail("a@x.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("123456")).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        User saved = userService.register("a@x.com", "123456", "A", "   ");

        assertNull(saved.getPhone());
        verify(userRepository, never()).findByPhone(any());
    }

    @Test
    void register_soDienThoaiTrung_baoLoi() {
        when(userRepository.findByEmail("a@x.com")).thenReturn(Optional.empty());
        when(userRepository.findByPhone("0901234567")).thenReturn(Optional.of(user(5, "b@x.com", "0901234567")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> userService.register("a@x.com", "123456", "A", "0901234567"));

        assertEquals("Số điện thoại đã được sử dụng!", ex.getMessage());
        verify(userRepository, never()).save(any());
    }

    @Test
    void register_emailTrung_baoLoi() {
        when(userRepository.findByEmail("a@x.com")).thenReturn(Optional.of(user(5, "a@x.com", null)));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> userService.register("a@x.com", "123456", "A", null));

        assertEquals("Email đã được sử dụng!", ex.getMessage());
    }

    @Test
    void updateProfile_khongBaoTrungVoiChinhMinh() {
        User self = user(1, "a@x.com", "0901234567");
        when(userRepository.findById(1)).thenReturn(Optional.of(self));
        when(userRepository.findByPhone("0901234567")).thenReturn(Optional.of(self));
        when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        User saved = userService.updateProfile(1, "Tên mới", "a@x.com", "0901234567");

        assertEquals("Tên mới", saved.getFullName());
    }

    @Test
    void updateProfile_soDienThoaiCuaTaiKhoanKhac_baoLoi() {
        User self = user(1, "a@x.com", null);
        when(userRepository.findById(1)).thenReturn(Optional.of(self));
        when(userRepository.findByPhone("0907654321")).thenReturn(Optional.of(user(2, "b@x.com", "0907654321")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> userService.updateProfile(1, "A", "a@x.com", "0907654321"));

        assertEquals("Số điện thoại đã được sử dụng!", ex.getMessage());
        verify(userRepository, never()).save(any());
    }

    @Test
    void updateProfile_emailCuaTaiKhoanKhac_baoLoi() {
        User self = user(1, "a@x.com", null);
        when(userRepository.findById(1)).thenReturn(Optional.of(self));
        when(userRepository.findByEmail("b@x.com")).thenReturn(Optional.of(user(2, "b@x.com", null)));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> userService.updateProfile(1, "A", "b@x.com", null));

        assertEquals("Email đã được sử dụng!", ex.getMessage());
    }

    @Test
    void updateProfile_xoaSoDienThoai_luuNull() {
        User self = user(1, "a@x.com", "0901234567");
        when(userRepository.findById(1)).thenReturn(Optional.of(self));
        when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        User saved = userService.updateProfile(1, "A", "a@x.com", "");

        assertNull(saved.getPhone());
    }
}
