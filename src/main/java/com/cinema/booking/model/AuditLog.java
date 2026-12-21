package com.cinema.booking.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "audit_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user; // Staff who did the action

    @Column(nullable = false, length = 50)
    private String action; // e.g., "CREATE_TICKET", "CANCEL_TICKET"

    @Column(name = "entity_name", nullable = false, length = 50)
    private String entityName; // e.g., "ORDER", "MOVIE"

    @Column(name = "entity_id", nullable = false)
    private Integer entityId;

    @Column(name = "detail", columnDefinition = "NVARCHAR(MAX)")
    private String details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
