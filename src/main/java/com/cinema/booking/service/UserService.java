package com.cinema.booking.service;

import com.cinema.booking.model.User;
import com.cinema.booking.model.enums.UserRole;
import com.cinema.booking.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    /** SĐT không bắt buộc: để trống thì lưu NULL (không lưu chuỗi rỗng). */
    private static String normalizePhone(String phone) {
        if (phone == null) {
            return null;
        }
        String p = phone.trim();
        return p.isEmpty() ? null : p;
    }

    /** SĐT (nếu có) không được trùng với tài khoản khác; selfId = tài khoản đang sửa (null khi tạo mới). */
    private void assertPhoneAvailable(String phone, Integer selfId) {
        if (phone == null) {
            return;
        }
        userRepository.findByPhone(phone)
                .filter(u -> !u.getId().equals(selfId))
                .ifPresent(u -> {
                    throw new RuntimeException("Số điện thoại đã được sử dụng!");
                });
    }

    public User register(String email, String password, String fullName, String phone) {
        phone = normalizePhone(phone);
        if (userRepository.findByEmail(email).isPresent()) {
            throw new RuntimeException("Email đã được sử dụng!");
        }
        assertPhoneAvailable(phone, null);
        User user = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(password))
                .fullName(fullName)
                .phone(phone)
                .role(UserRole.CUSTOMER)
                .isActive(true)
                .build();
        return userRepository.save(user);
    }

    public User createEmployee(String email, String password, String fullName, String phone, UserRole role,
            boolean isActive) {
        phone = normalizePhone(phone);
        if (userRepository.findByEmail(email).isPresent()) {
            throw new RuntimeException("Email đã được sử dụng!");
        }
        assertPhoneAvailable(phone, null);
        User user = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(password))
                .fullName(fullName)
                .phone(phone)
                .role(role != null ? role : UserRole.STAFF)
                .isActive(isActive)
                .build();
        return userRepository.save(user);
    }

    /**
     * Cập nhật thông tin tài khoản nhân viên/quản trị (dùng cho trang "Quản lý tài
     * khoản"):
     * họ tên, SĐT, email, vai trò, trạng thái hoạt động, và mật khẩu mới (nếu có
     * nhập).
     */
    public User updateEmployeeAccount(Integer id, String email, String password, String fullName,
            String phone, UserRole role, boolean isActive) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Tài khoản không tồn tại!"));

        if (email != null && !email.equalsIgnoreCase(user.getEmail())
                && userRepository.findByEmail(email).isPresent()) {
            throw new RuntimeException("Email đã được sử dụng bởi tài khoản khác!");
        }

        phone = normalizePhone(phone);
        assertPhoneAvailable(phone, user.getId());
        user.setEmail(email);
        user.setFullName(fullName);
        user.setPhone(phone);
        if (role != null) {
            user.setRole(role);
        }
        user.setIsActive(isActive);
        if (password != null && !password.isBlank()) {
            user.setPasswordHash(passwordEncoder.encode(password));
        }
        return userRepository.save(user);
    }

    /**
     * Danh sách tài khoản nội bộ (STAFF/ADMIN) cho trang "Quản lý tài khoản",
     * có thể lọc theo từ khóa (họ tên, email, SĐT).
     */
    public List<User> findAccounts(List<UserRole> roles, String keyword) {
        List<User> users = userRepository.findByRoleIn(roles);
        if (keyword == null || keyword.isBlank()) {
            return users;
        }
        String kw = keyword.trim().toLowerCase();
        return users.stream()
                .filter(u -> (u.getFullName() != null && u.getFullName().toLowerCase().contains(kw))
                        || (u.getEmail() != null && u.getEmail().toLowerCase().contains(kw))
                        || (u.getPhone() != null && u.getPhone().toLowerCase().contains(kw)))
                .collect(Collectors.toList());
    }

    public Optional<User> findByUsername(String email) {
        // Spring Security uses username, we map it to email
        return userRepository.findByEmail(email);
    }

    public Optional<User> findById(Integer id) {
        return userRepository.findById(id);
    }

    public List<User> findByRole(UserRole role) {
        return userRepository.findByRole(role);
    }

    public List<User> findAll() {
        return userRepository.findAll();
    }

    public User updateProfile(Integer userId, String fullName, String email, String phone) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User không tồn tại!"));
        phone = normalizePhone(phone);
        if (email != null && !email.equalsIgnoreCase(user.getEmail())
                && userRepository.findByEmail(email).isPresent()) {
            throw new RuntimeException("Email đã được sử dụng!");
        }
        assertPhoneAvailable(phone, user.getId());
        user.setFullName(fullName);
        user.setEmail(email);
        user.setPhone(phone);
        return userRepository.save(user);
    }

    public void deleteUser(Integer id) {
        userRepository.deleteById(id);
    }

    public long countByRole(UserRole role) {
        return userRepository.countByRole(role);
    }
}
