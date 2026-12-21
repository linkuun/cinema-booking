package com.cinema.booking.model;

import com.cinema.booking.model.enums.MovieStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Nationalized;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "movies")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Movie {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Nationalized
    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private Short duration;

    @Nationalized
    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String description;

    @Column(name = "trailer_url", length = 500)
    private String trailerUrl;

    @Column(name = "poster_url", nullable = false, length = 500)
    private String posterUrl;

    @Nationalized
    @Column(length = 150)
    private String director;

    @Nationalized
    @Column(name = "cast_members", length = 500)
    private String castMembers;

    @Nationalized
    @Column(length = 200)
    private String genre;

    @Nationalized
    @Column(length = 100)
    private String language;

    @Nationalized
    @Column(name = "age_rating", nullable = false, length = 10)
    private String ageRating;

    @Column(name = "release_date", nullable = false)
    private LocalDate releaseDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Builder.Default

    @Column(name = "movie_group", nullable = false)
    private Byte movieGroup = 1;

    @Builder.Default

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MovieStatus status = MovieStatus.UPCOMING;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    // Ngày cuối cùng đã chạy đánh giá nhóm phim tự động (chống chạy trùng trong cùng 1 ngày —
    // xem MovieService.runLifecycleEngine). null nghĩa là phim chưa từng được đánh giá lần nào.
    @Column(name = "last_group_evaluation_date")
    private LocalDate lastGroupEvaluationDate;

    @PrePersist
    public void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}


