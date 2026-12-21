package com.cinema.booking.model;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "group_quota_configs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroupQuotaConfig {
    @Id
    @Column(name = "movie_group", nullable = false)
    private Byte movieGroup;

    @Column(name = "quota_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal quotaPercentage;
}
