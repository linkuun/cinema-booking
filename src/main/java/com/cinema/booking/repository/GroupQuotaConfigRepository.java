package com.cinema.booking.repository;

import com.cinema.booking.model.GroupQuotaConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface GroupQuotaConfigRepository extends JpaRepository<GroupQuotaConfig, Byte> {
}

