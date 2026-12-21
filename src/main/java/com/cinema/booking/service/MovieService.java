package com.cinema.booking.service;

import com.cinema.booking.model.Movie;
import com.cinema.booking.model.Showtime;
import com.cinema.booking.model.enums.ChangeReason;
import com.cinema.booking.model.enums.MovieStatus;
import com.cinema.booking.repository.MovieRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MovieService {

    private final MovieRepository movieRepository;
    private final com.cinema.booking.repository.ShowtimeRepository showtimeRepository;
    private final com.cinema.booking.repository.MovieGroupHistoryRepository movieGroupHistoryRepository;
    private final com.cinema.booking.repository.SeatRepository seatRepository;
    private final com.cinema.booking.repository.TicketRepository ticketRepository;

    public List<Movie> search(String keyword, Byte group, boolean ended) {
        String kw = stripAccents(keyword);
        return movieRepository.findAll().stream()
                .filter(m -> ended
                        ? m.getStatus() == com.cinema.booking.model.enums.MovieStatus.ENDED
                        : m.getStatus() != com.cinema.booking.model.enums.MovieStatus.ENDED)
                .filter(m -> kw.isBlank() || stripAccents(m.getTitle()).contains(kw))
                .filter(m -> group == null || group.equals(m.getMovieGroup()))
                .sorted((a, b) -> {
                    if (!ended) {
                        int statusOrderA = a.getStatus() == com.cinema.booking.model.enums.MovieStatus.SHOWING ? 0 : 1;
                        int statusOrderB = b.getStatus() == com.cinema.booking.model.enums.MovieStatus.SHOWING ? 0 : 1;
                        if (statusOrderA != statusOrderB)
                            return statusOrderA - statusOrderB;
                    }
                    return b.getReleaseDate().compareTo(a.getReleaseDate());
                })
                .collect(java.util.stream.Collectors.toList());
    }

    /**
     * Bỏ dấu tiếng Việt + chuyển thường, dùng cho tìm kiếm không cần gõ dấu
     * chính xác (VD: gõ "ke" vẫn tìm ra "Kẻ Trộm...", "Về Kể...").
     */
    private String stripAccents(String input) {
        if (input == null)
            return "";
        String normalized = java.text.Normalizer.normalize(input.trim(), java.text.Normalizer.Form.NFD);
        normalized = normalized.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        normalized = normalized.replace('đ', 'd').replace('Đ', 'D');
        return normalized.toLowerCase();
    }

    public List<Movie> findAll() {
        return movieRepository.findAll();
    }

    public List<Movie> findNowShowing() {
        return movieRepository.findByStatusOrderByReleaseDateDesc(MovieStatus.SHOWING);
    }

    public List<Movie> findComingSoon() {
        return movieRepository.findByStatusOrderByReleaseDateDesc(MovieStatus.UPCOMING);
    }

    public Optional<Movie> findById(Integer id) {
        return movieRepository.findById(id);
    }

    public Movie save(Movie movie) {
        return movieRepository.save(movie);
    }

    public void delete(Integer id) {
        movieRepository.findById(id).ifPresent(movie -> {
            movie.setStatus(MovieStatus.ENDED);
            movieRepository.save(movie);
        });
    }

    // Tính lại trạng thái ngay khi lưu — không đợi cron đêm hay lúc khởi động app.
    // Nhóm phim (movieGroup) KHÔNG còn được Admin chỉnh tay nữa: phim mới luôn bắt
    // đầu ở
    // Nhóm 1 (giá trị mặc định của field), phim sửa thì giữ nguyên nhóm hiện tại —
    // việc đổi
    // nhóm chỉ do runLifecycleEngine() tự động quyết định theo tỷ lệ lấp đầy.
    public Movie saveMovieWithHistory(Movie movie) {
        // Chặn lưu endDate nếu phim vẫn còn suất chiếu đã lên lịch SAU ngày kết thúc đó
        if (movie.getId() != null && movie.getEndDate() != null) {
            java.time.LocalDateTime cutoff = movie.getEndDate().atTime(java.time.LocalTime.MAX);
            java.util.List<Showtime> conflictShowtimes = showtimeRepository.findByMovieId(movie.getId()).stream()
                    .filter(s -> s.getStatus() == com.cinema.booking.model.enums.ShowtimeStatus.SCHEDULED)
                    .filter(s -> s.getStartTime().isAfter(cutoff))
                    .sorted(java.util.Comparator.comparing(Showtime::getStartTime))
                    .toList();
            if (!conflictShowtimes.isEmpty()) {
                java.time.LocalDateTime nearest = conflictShowtimes.get(0).getStartTime();
                throw new RuntimeException("Không thể đặt ngày kết thúc " + movie.getEndDate()
                        + " vì phim vẫn còn " + conflictShowtimes.size()
                        + " suất chiếu sau ngày này (gần nhất: " + nearest
                        + "). Vui lòng xoá hoặc dời các suất chiếu đó ở trang Lịch Chiếu trước.");
            }
        }

        // Tính lại trạng thái ngay khi lưu — không đợi cron đêm hay lúc khởi động app
        java.time.LocalDate today = java.time.LocalDate.now();
        if (movie.getStatus() == com.cinema.booking.model.enums.MovieStatus.UPCOMING
                && movie.getReleaseDate() != null && !movie.getReleaseDate().isAfter(today)) {
            movie.setStatus(com.cinema.booking.model.enums.MovieStatus.SHOWING);
        } else if (movie.getStatus() == com.cinema.booking.model.enums.MovieStatus.SHOWING
                && movie.getEndDate() != null && movie.getEndDate().isBefore(today)) {
            movie.setStatus(com.cinema.booking.model.enums.MovieStatus.ENDED);
        } else if (movie.getStatus() == com.cinema.booking.model.enums.MovieStatus.SHOWING
                && movie.getReleaseDate() != null && movie.getReleaseDate().isAfter(today)) {
            // Tự sửa dữ liệu sai lệch: đang đánh dấu "Đang chiếu" nhưng ngày chiếu vẫn ở
            // tương lai
            movie.setStatus(com.cinema.booking.model.enums.MovieStatus.UPCOMING);
        }

        return movieRepository.save(movie);
    }

    /**
     * Lý do đổi nhóm bằng tiếng Việt cho bảng "Lịch sử nhóm" (UC-07). Với AUTO_OCCUPANCY mô tả theo ngưỡng
     * đã áp dụng (cùng các hằng số ngưỡng của engine bên dưới).
     */
    public static String describeChangeReason(ChangeReason reason, Byte previousGroup, Byte newGroup) {
        if (reason == null) {
            return "—";
        }
        return switch (reason) {
            case AUTO_OCCUPANCY -> {
                int from = previousGroup != null ? previousGroup : 0;
                int to = newGroup != null ? newGroup : 0;
                if (from == 1 && to == 2) {
                    yield "Tỷ lệ lấp đầy dưới " + Math.round(DOWNGRADE_1_TO_2 * 100) + "%";
                } else if (from == 2 && to == 3) {
                    yield "Tỷ lệ lấp đầy dưới " + Math.round(DOWNGRADE_2_TO_3 * 100) + "%";
                } else if (from == 2 && to == 1) {
                    yield "Tỷ lệ lấp đầy từ " + Math.round(UPGRADE_2_TO_1 * 100) + "% trở lên";
                } else if (from == 3 && to == 2) {
                    yield "Tỷ lệ lấp đầy từ " + Math.round(UPGRADE_3_TO_2 * 100) + "% trở lên";
                }
                yield "Tự động theo tỷ lệ lấp đầy";
            }
            case AUTO_WEEKLY -> "Đánh giá tự động hằng tuần";
            case AUTO_END -> "Tự động kết thúc chiếu";
            case MANUAL_OVERRIDE -> "Admin đổi nhóm bằng tay";
            case MANUAL_END -> "Admin kết thúc chiếu bằng tay";
        };
    }

    public List<com.cinema.booking.model.MovieGroupHistory> getGroupHistory(Integer movieId) {
        return movieGroupHistoryRepository.findByMovieIdOrderByChangedAtDesc(movieId);
    }

    public long count() {
        return movieRepository.findByStatusOrderByReleaseDateDesc(MovieStatus.SHOWING).size()
                + movieRepository.findByStatusOrderByReleaseDateDesc(MovieStatus.UPCOMING).size();
    }

    // Ngưỡng tỷ lệ lấp đầy (occupancy) để tự động điều chỉnh nhóm phim — dùng kỹ
    // thuật
    // "hysteresis" (ngưỡng hạ và ngưỡng nâng lệch nhau) để tránh phim dao động
    // quanh 1 mốc
    // bị nhảy nhóm liên tục mỗi ngày.
    private static final int GROUP_OBSERVATION_DAYS = 7; // 7 ngày đầu kể từ ngày khởi chiếu: chỉ quan sát
    private static final int OCCUPANCY_WINDOW_DAYS = 7; // cửa sổ trượt 7 ngày gần nhất
    private static final double DOWNGRADE_1_TO_2 = 0.40;
    private static final double DOWNGRADE_2_TO_3 = 0.25;
    private static final double UPGRADE_2_TO_1 = 0.60;
    private static final double UPGRADE_3_TO_2 = 0.45;

    /**
     * Chạy MỖI NGÀY (00:05, xem ScheduledTasks): cập nhật trạng thái phim theo ngày
     * thật
     * (UPCOMING -> SHOWING -> ENDED, và CHỈ ENDED khi Admin đã tự đặt endDate —
     * không có
     * cơ chế tự kết thúc theo occupancy) và tự động điều chỉnh nhóm ưu tiên (1/2/3)
     * theo
     * tỷ lệ lấp đầy ghế thực tế của 7 ngày gần nhất. Toàn bộ luật nghiệp vụ:
     *
     * 1) Phim mới luôn bắt đầu ở Nhóm 1 (giá trị mặc định của field movieGroup).
     * 2) 7 ngày đầu kể từ releaseDate: không đánh giá, giữ nguyên nhóm.
     * 3) Từ ngày thứ 8: occupancy = tổng vé đã bán / tổng số ghế, cộng dồn qua các
     * suất
     * chiếu ĐÃ KẾT THÚC trong 7 ngày gần nhất (suất chưa diễn ra không tính).
     * 4-7) So occupancy với ngưỡng hysteresis để hạ/nâng đúng 1 bậc.
     * 8) Mỗi lần chạy chỉ đổi tối đa 1 bậc (tự nhiên đúng vì mỗi nhánh if chỉ nhích
     * 1 bậc).
     * 9) Chỉ ghi MovieGroupHistory khi THỰC SỰ đổi nhóm.
     * 10) Không có chiều tự động ENDED theo occupancy.
     * 12) Không có suất chiếu nào đã kết thúc trong cửa sổ 7 ngày -> bỏ qua hôm
     * nay.
     * 13) Chống chạy trùng trong cùng 1 ngày qua field
     * Movie.lastGroupEvaluationDate.
     */
    @org.springframework.transaction.annotation.Transactional
    public void runLifecycleEngine(java.time.LocalDate today) {
        for (Movie movie : movieRepository.findAll()) {
            // (1) Cập nhật trạng thái theo ngày thật — luôn chạy trước
            if (movie.getStatus() == MovieStatus.UPCOMING && !movie.getReleaseDate().isAfter(today)) {
                movie.setStatus(MovieStatus.SHOWING);
                movieRepository.save(movie);
            } else if (movie.getStatus() == MovieStatus.SHOWING
                    && movie.getEndDate() != null && movie.getEndDate().isBefore(today)) {
                // endDate là ngày chiếu cuối (bao gồm): chỉ kết thúc khi đã qua endDate.
                // Đây là CÁCH DUY NHẤT một phim được chuyển ENDED.
                movie.setStatus(MovieStatus.ENDED);
                movieRepository.save(movie);
                continue;
            }

            if (movie.getStatus() != MovieStatus.SHOWING)
                continue;

            // (13) Chống chạy trùng trong cùng 1 ngày
            if (movie.getLastGroupEvaluationDate() != null && !movie.getLastGroupEvaluationDate().isBefore(today)) {
                continue;
            }

            // (2) 7 ngày đầu tiên kể từ ngày khởi chiếu: chỉ quan sát, chưa đánh giá
            long daysSinceRelease = java.time.temporal.ChronoUnit.DAYS.between(movie.getReleaseDate(), today);
            if (daysSinceRelease < GROUP_OBSERVATION_DAYS) {
                continue;
            }

            // (3) Tính occupancy 7 ngày gần nhất, chỉ tính suất đã kết thúc
            java.time.LocalDateTime now = today.atStartOfDay();
            java.time.LocalDateTime from = now.minusDays(OCCUPANCY_WINDOW_DAYS);
            List<Showtime> endedShowtimes = showtimeRepository.findEndedByMovieBetween(movie.getId(), from, now);

            if (endedShowtimes.isEmpty()) {
                // (12) Phòng thủ: không có suất nào đã kết thúc -> bỏ qua hôm nay, KHÔNG cập
                // nhật lastGroupEvaluationDate để lần chạy kế tiếp vẫn thử lại.
                continue;
            }

            long totalSeats = 0;
            long totalSold = 0;
            for (Showtime st : endedShowtimes) {
                totalSeats += seatRepository.countByRoomId(st.getRoom().getId());
                totalSold += ticketRepository.countValidByShowtimeId(st.getId());
            }
            if (totalSeats == 0) {
                continue;
            }
            double occupancy = (double) totalSold / totalSeats;

            // (4)-(7) So ngưỡng hysteresis, mỗi lần chỉ nhích tối đa 1 bậc
            Byte currentGroup = movie.getMovieGroup();
            Byte targetGroup = currentGroup;
            if (currentGroup != null) {
                if (currentGroup == 1 && occupancy < DOWNGRADE_1_TO_2) {
                    targetGroup = 2;
                } else if (currentGroup == 2 && occupancy < DOWNGRADE_2_TO_3) {
                    targetGroup = 3;
                } else if (currentGroup == 2 && occupancy >= UPGRADE_2_TO_1) {
                    targetGroup = 1;
                } else if (currentGroup == 3 && occupancy >= UPGRADE_3_TO_2) {
                    targetGroup = 2;
                }
            }

            // (9) Chỉ ghi lịch sử khi THỰC SỰ đổi nhóm
            if (!targetGroup.equals(currentGroup)) {
                movie.setMovieGroup(targetGroup);
                logGroupChange(movie, currentGroup, targetGroup, ChangeReason.AUTO_OCCUPANCY, today, occupancy, null);
            }
            movie.setLastGroupEvaluationDate(today);
            movieRepository.save(movie);
        }
    }

    // Lưu ý: tham số "weekStart" giờ mang giá trị là NGÀY chạy đánh giá (engine đã
    // chuyển
    // từ chạy hằng tuần sang chạy hằng ngày) — giữ nguyên tên field để không phải
    // đổi tên
    // cột trong bảng movie_group_history.
    private void logGroupChange(Movie movie, Byte previousGroup, Byte newGroup, ChangeReason reason,
            java.time.LocalDate weekStart, Double occupancyRate, com.cinema.booking.model.User admin) {
        com.cinema.booking.model.MovieGroupHistory history = com.cinema.booking.model.MovieGroupHistory.builder()
                .movie(movie)
                .previousGroup(previousGroup)
                .movieGroup(newGroup)
                .changeReason(reason)
                .weekStart(weekStart)
                .occupancySnapshot(occupancyRate != null
                        ? java.math.BigDecimal.valueOf(occupancyRate * 100).setScale(2, java.math.RoundingMode.HALF_UP)
                        : null)
                .changedByUser(admin)
                .build();
        movieGroupHistoryRepository.save(history);
    }

    /**
     * Quét toàn bộ phim, tự sửa các trường hợp status mâu thuẫn với ngày tháng —
     * ví dụ dữ liệu cũ/seed có status=SHOWING nhưng releaseDate vẫn ở tương lai.
     */
    public void fixInconsistentStatuses() {
        java.time.LocalDate today = java.time.LocalDate.now();
        for (Movie m : movieRepository.findAll()) {
            boolean changed = false;
            if (m.getStatus() == com.cinema.booking.model.enums.MovieStatus.SHOWING
                    && m.getReleaseDate() != null && m.getReleaseDate().isAfter(today)) {
                m.setStatus(com.cinema.booking.model.enums.MovieStatus.UPCOMING);
                changed = true;
            } else if (m.getStatus() == com.cinema.booking.model.enums.MovieStatus.UPCOMING
                    && m.getReleaseDate() != null && !m.getReleaseDate().isAfter(today)) {
                m.setStatus(com.cinema.booking.model.enums.MovieStatus.SHOWING);
                changed = true;
            } else if (m.getStatus() == com.cinema.booking.model.enums.MovieStatus.SHOWING
                    && m.getEndDate() != null && m.getEndDate().isBefore(today)) {
                m.setStatus(com.cinema.booking.model.enums.MovieStatus.ENDED);
                changed = true;
            }
            if (changed) {
                movieRepository.save(m);
            }
        }
    }
}
