package com.cinema.booking.repository;

import com.cinema.booking.model.User;
import com.cinema.booking.model.enums.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Integer> {
    Optional<User> findByEmail(String email);

    Optional<User> findByPhone(String phone);

    List<User> findByRole(UserRole role);

    List<User> findByRoleIn(Collection<UserRole> roles);

    long countByRole(UserRole role);
}
