package com.cinema.booking.model;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "system_config")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SystemConfig {
    @Id
    private Byte id;

    @Column(name = "min_guaranteed_run_days", nullable = false)
    private Integer minGuaranteedRunDays;

    @Column(name = "downgrade_n1_to_n2", nullable = false, precision = 5, scale = 2)
    private BigDecimal downgradeN1ToN2;

    @Column(name = "downgrade_n2_to_n3", nullable = false, precision = 5, scale = 2)
    private BigDecimal downgradeN2ToN3;

    @Column(name = "downgrade_n3_to_end", nullable = false, precision = 5, scale = 2)
    private BigDecimal downgradeN3ToEnd;

    @Column(name = "upgrade_n2_to_n1", nullable = false, precision = 5, scale = 2)
    private BigDecimal upgradeN2ToN1;

    @Column(name = "upgrade_n3_to_n2", nullable = false, precision = 5, scale = 2)
    private BigDecimal upgradeN3ToN2;

    @Column(name = "max_run_days_group1", nullable = false)
    private Integer maxRunDaysGroup1;

    @Column(name = "max_run_days_group2", nullable = false)
    private Integer maxRunDaysGroup2;

    @Column(name = "max_run_days_group3", nullable = false)
    private Integer maxRunDaysGroup3;

    @Column(name = "max_room_share_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal maxRoomSharePercentage;

    @Column(name = "scheduling_window_days", nullable = false)
    private Integer schedulingWindowDays;

    @Column(name = "seat_hold_duration_minutes", nullable = false)
    private Integer seatHoldDurationMinutes;

    @Column(name = "payment_processing_timeout_minutes", nullable = false)
    private Integer paymentProcessingTimeoutMinutes;

    @Column(name = "payment_gateway_timeout_seconds", nullable = false)
    private Integer paymentGatewayTimeoutSeconds;

    @Column(name = "auto_schedule_last_processed_date")
    private java.time.LocalDate autoScheduleLastProcessedDate;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
