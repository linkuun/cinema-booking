package com.cinema.booking.config;

import com.cinema.booking.model.User;
import com.cinema.booking.model.enums.UserRole;
import com.cinema.booking.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@Profile({ "dev", "local" })
@RequiredArgsConstructor
public class DatabaseSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) throws Exception {
        // Ensure Admin Account
        Optional<User> adminOpt = userRepository.findByEmail("admin@cinema.com");
        if (adminOpt.isEmpty()) {
            User admin = User.builder()
                    .email("admin@cinema.com")
                    .passwordHash(passwordEncoder.encode("123456"))
                    .fullName("Quản Trị Viên")
                    .phone("0901234567")
                    .role(UserRole.ADMIN)
                    .isActive(true)
                    .build();
            userRepository.save(admin);
            System.out.println("======================================================");
            System.out.println("Đã tạo mới tài khoản admin: admin@cinema.com / 123456");
            System.out.println("======================================================");
        }

        // Ensure Staff Account
        Optional<User> staffOpt = userRepository.findByEmail("staff@cinema.com");
        if (staffOpt.isEmpty()) {
            User staff = User.builder()
                    .email("staff@cinema.com")
                    .passwordHash(passwordEncoder.encode("123456"))
                    .fullName("Nhân viên Mẫu")
                    .phone("0987654321")
                    .role(UserRole.STAFF)
                    .isActive(true)
                    .build();
            userRepository.save(staff);
            System.out.println("======================================================");
            System.out.println("Đã tạo tài khoản nhân viên: staff@cinema.com / 123456");
            System.out.println("======================================================");
        }
    }
}
