package com.cinema.booking.service;

import com.cinema.booking.model.*;
import com.cinema.booking.model.enums.*;
import com.cinema.booking.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AutoSchedulingService {

    private final MovieRepository movieRepository;
    private final RoomRepository roomRepository;
    private final ShowtimeService showtimeService;
    private final GroupQuotaConfigRepository groupQuotaConfigRepository;
    private final AutoScheduleLogRepository autoScheduleLogRepository;
    private final SystemConfigRepository systemConfigRepository;

    private static final LocalTime OPEN_TIME = LocalTime.of(6, 0);
    // Giờ "đóng cửa mềm": suất chiếu không được BẮT ĐẦU sau mốc này (được phép kết
    // thúc muộn hơn)
    private static final LocalTime LAST_START_TIME = LocalTime.of(23, 59);
    private static final double ANTI_MONOPOLY_MAX_SHARE = 0.6; // tối đa 60% suất/phòng/ngày cho 1 phim
    private static final int AVG_BLOCK_MINUTES = 135; // ước lượng trung bình để tính tổng năng lực ngày

    private record FreeGap(LocalDateTime start, LocalDateTime end) {
        long minutes() {
            return Duration.between(start, end).toMinutes();
        }
    }

    /**
     * Tự động xếp thêm suất chiếu còn thiếu cho tất cả phim đang chiếu, trong 1
     * ngày cụ thể.
     * An toàn để gọi lại nhiều lần trong ngày — chỉ lấp phần CÒN THIẾU so với
     * quota,
     * không tạo trùng vì luôn tính lại số suất đã có trước khi xếp thêm.
     */
    /**
     * Cơ chế "cửa sổ trượt N ngày + tự chạy bù": mỗi khi được gọi (cron hàng đêm
     * hoặc lúc app khởi động), tự tính từ mốc "ngày cuối cùng đã xử lý" (lưu ở
     * system_config) tới hôm qua — với MỖI ngày trong khoảng đó, xếp lịch cho
     * đúng ngày+windowDays. An toàn tuyệt đối khi app từng bị tắt vài ngày:
     * chạy bù đủ từng ngày một, không bỏ sót, không chạy trùng.
     */
    @org.springframework.transaction.annotation.Transactional
    public void runCatchUpAndSchedule() {
        SystemConfig config = systemConfigRepository.findById((byte) 1).orElse(null);
        if (config == null) {
            log.warn("Chưa có system_config — bỏ qua auto-schedule catch-up.");
            return;
        }
        int windowDays = config.getSchedulingWindowDays() != null ? config.getSchedulingWindowDays() : 7;
        LocalDate yesterday = LocalDate.now().minusDays(1);
        LocalDate lastProcessed = config.getAutoScheduleLastProcessedDate();

        if (lastProcessed == null) {
            // Lần đầu chạy: xếp sẵn nguyên cửa sổ N ngày tới để có dữ liệu ngay,
            // rồi coi "hôm qua" là mốc khởi điểm cho các lần chạy bù sau này.
            for (int i = 0; i < windowDays; i++) {
                autoScheduleForDate(LocalDate.now().plusDays(i));
            }
            config.setAutoScheduleLastProcessedDate(yesterday);
            systemConfigRepository.save(config);
            return;
        }

        LocalDate day = lastProcessed.plusDays(1);
        while (!day.isAfter(yesterday)) {
            LocalDate target = day.plusDays(windowDays);
            log.info("Auto-schedule chạy bù cho ngày đã qua {} -> xếp lịch ngày {}", day, target);
            autoScheduleForDate(target);
            config.setAutoScheduleLastProcessedDate(day);
            systemConfigRepository.save(config);
            day = day.plusDays(1);
        }
    }

    public void autoScheduleForDate(LocalDate date) {
        List<Room> rooms = roomRepository.findByStatus(RoomStatus.ACTIVE);
        if (rooms.isEmpty()) {
            log.warn("Không có phòng chiếu ACTIVE nào — bỏ qua auto-schedule ngày {}", date);
            return;
        }

        List<Movie> showingMovies = movieRepository.findByStatusOrderByReleaseDateDesc(MovieStatus.SHOWING)
                .stream()
                .filter(m -> m.getEndDate() == null || !m.getEndDate().isBefore(date))
                .filter(m -> !m.getReleaseDate().isAfter(date))
                .toList();
        if (showingMovies.isEmpty()) {
            return;
        }

        Map<Byte, List<Movie>> byGroup = new TreeMap<>();
        for (Movie m : showingMovies) {
            byGroup.computeIfAbsent(m.getMovieGroup(), k -> new ArrayList<>()).add(m);
        }

        int totalCapacity = estimateTotalCapacity(rooms, date);
        int roomRotation = 0;

        for (Map.Entry<Byte, List<Movie>> entry : byGroup.entrySet()) {
            Byte group = entry.getKey();
            List<Movie> movies = entry.getValue();
            double quotaPercent = groupQuotaConfigRepository.findById(group)
                    .map(g -> g.getQuotaPercentage().doubleValue())
                    .orElse(defaultQuotaPercent(group));
            int targetForGroup = (int) Math.round(quotaPercent / 100.0 * totalCapacity);
            int targetPerMovie = movies.isEmpty() ? 0 : Math.max(1, targetForGroup / movies.size());
            SlotType preferredSlot = preferredSlotTypeForGroup(group);

            for (Movie movie : movies) {
                int existing = showtimeService.findByMovieAndDate(movie.getId(), date).size();
                int needed = targetPerMovie - existing;

                for (int i = 0; i < needed; i++) {
                    Room chosenRoom = null;
                    LocalDateTime chosenStart = null;
                    boolean degraded = false;

                    // Vòng 1: ưu tiên đúng khung giờ (vàng/thường/thấp điểm) theo nhóm phim
                    for (int attempt = 0; attempt < rooms.size() && chosenRoom == null; attempt++) {
                        Room room = rooms.get((roomRotation + attempt) % rooms.size());
                        if (violatesAntiMonopoly(room, movie, date))
                            continue;
                        FreeGap gap = findGap(room, movie, date, movie.getDuration() + 15, preferredSlot, true);
                        if (gap != null) {
                            chosenRoom = room;
                            chosenStart = gap.start();
                        }
                    }
                    // Vòng 2 (fallback): chấp nhận bất kỳ khung giờ trống nào còn lại — ghi nhận
                    // "degraded"
                    if (chosenRoom == null) {
                        for (int attempt = 0; attempt < rooms.size() && chosenRoom == null; attempt++) {
                            Room room = rooms.get((roomRotation + attempt) % rooms.size());
                            if (violatesAntiMonopoly(room, movie, date))
                                continue;
                            FreeGap gap = findGap(room, movie, date, movie.getDuration() + 15, preferredSlot, false);
                            if (gap != null) {
                                chosenRoom = room;
                                chosenStart = gap.start();
                                degraded = true;
                            }
                        }
                    }

                    roomRotation++;

                    if (chosenRoom == null) {
                        logResult(date, movie, ScheduleResult.INSUFFICIENT_SLOT, false);
                        break; // hết chỗ cho phim này hôm nay, không thử tiếp
                    }

                    try {
                        Showtime showtime = Showtime.builder()
                                .movie(movie)
                                .room(chosenRoom)
                                .startTime(chosenStart)
                                .status(ShowtimeStatus.SCHEDULED)
                                .isDegradedSlot(degraded)
                                .build();
                        showtimeService.save(showtime);
                        logResult(date, movie, ScheduleResult.SCHEDULED, degraded);
                    } catch (RuntimeException e) {
                        log.warn("Auto-schedule thất bại cho phim '{}' ngày {}: {}", movie.getTitle(), date,
                                e.getMessage());
                        logResult(date, movie, ScheduleResult.INSUFFICIENT_SLOT, false);
                    }
                }
            }
        }

        // Sau khi xếp đủ theo quota từng nhóm (có thể còn dư slot do làm tròn số),
        // lấp nốt mọi khoảng trống còn đủ chỗ để phòng không bị bỏ trống nhiều.
        fillRemainingGaps(rooms, showingMovies, date);
    }

    private boolean violatesAntiMonopoly(Room room, Movie movie, LocalDate date) {
        List<Showtime> roomShowtimes = showtimeService.findByRoomAndDate(room.getId(), date);
        if (roomShowtimes.size() < 2)
            return false;
        long sameMovie = roomShowtimes.stream().filter(s -> s.getMovie().getId().equals(movie.getId())).count();
        double shareIfAdded = (sameMovie + 1.0) / (roomShowtimes.size() + 1.0);
        return shareIfAdded > ANTI_MONOPOLY_MAX_SHARE;
    }

    /**
     * Duyệt round-robin qua mọi phim đang chiếu, nhét thêm suất vào bất kỳ
     * khoảng trống nào còn đủ chỗ ở từng phòng — tới khi không còn phim nào
     * vừa khoảng trống lớn nhất còn lại thì dừng phòng đó.
     */
    private void fillRemainingGaps(List<Room> rooms, List<Movie> showingMovies, LocalDate date) {
        if (showingMovies.isEmpty())
            return;
        int movieIndex = 0;

        for (Room room : rooms) {
            int safetyCounter = 0;
            while (safetyCounter++ < 30) {
                FreeGap biggestGap = computeFreeGaps(room, date).stream()
                        .max(Comparator.comparingLong(FreeGap::minutes))
                        .orElse(null);
                if (biggestGap == null)
                    break;

                Movie chosen = null;
                LocalDateTime chosenStart = null;
                for (int attempt = 0; attempt < showingMovies.size(); attempt++) {
                    Movie candidate = showingMovies.get((movieIndex + attempt) % showingMovies.size());
                    int blockMinutes = candidate.getDuration() + 15;
                    if (biggestGap.minutes() < blockMinutes)
                        continue;
                    if (violatesAntiMonopoly(room, candidate, date))
                        continue;
                    chosen = candidate;
                    chosenStart = biggestGap.start();
                    break;
                }
                if (chosen == null)
                    break;

                movieIndex++;
                try {
                    Showtime showtime = Showtime.builder()
                            .movie(chosen)
                            .room(room)
                            .startTime(chosenStart)
                            .status(ShowtimeStatus.SCHEDULED)
                            .isDegradedSlot(true)
                            .build();
                    showtimeService.save(showtime);
                    logResult(date, chosen, ScheduleResult.SCHEDULED, true);
                } catch (RuntimeException e) {
                    log.warn("Lấp trống thất bại cho phim '{}' phòng {} ngày {}: {}",
                            chosen.getTitle(), room.getName(), date, e.getMessage());
                    break;
                }
            }
        }
    }

    private FreeGap findGap(Room room, Movie movie, LocalDate date, int blockMinutes, SlotType preferredType,
            boolean mustMatchType) {
        FreeGap best = null;
        for (FreeGap gap : computeFreeGaps(room, date)) {
            if (gap.minutes() < blockMinutes)
                continue;
            LocalDateTime candidateEnd = gap.start().plusMinutes(blockMinutes);
            if (overlapsSameMovieElsewhere(movie, gap.start(), candidateEnd, date))
                continue;
            if (mustMatchType) {
                SlotType typeAtStart = showtimeService.detectSlotType(gap.start().toLocalTime(), date);
                if (typeAtStart != preferredType)
                    continue;
            }
            if (best == null || gap.start().isBefore(best.start())) {
                best = gap;
            }
        }
        return best;
    }

    /**
     * Kiểm tra 1 phim đã có suất chiếu nào (ở BẤT KỲ phòng nào) trùng giờ với
     * khoảng [start, end) đang xét chưa — không cho phép 1 phim chiếu song song
     * ở 2 phòng cùng lúc. Xét cả suất bắt đầu từ hôm trước có thể kéo dài qua nửa
     * đêm.
     */
    private boolean overlapsSameMovieElsewhere(Movie movie, LocalDateTime start, LocalDateTime end, LocalDate date) {
        List<Showtime> sameDay = showtimeService.findByMovieAndDate(movie.getId(), date);
        List<Showtime> prevDay = showtimeService.findByMovieAndDate(movie.getId(), date.minusDays(1));
        for (Showtime s : sameDay) {
            if (s.getStartTime().isBefore(end) && s.getEndTime().isAfter(start))
                return true;
        }
        for (Showtime s : prevDay) {
            if (s.getStartTime().isBefore(end) && s.getEndTime().isAfter(start))
                return true;
        }
        return false;
    }

    private List<FreeGap> computeFreeGaps(Room room, LocalDate date) {
        List<Showtime> existing = new ArrayList<>(showtimeService.findByRoomAndDate(room.getId(), date));
        existing.sort(Comparator.comparing(Showtime::getStartTime));

        LocalDateTime dayOpen = date.atTime(OPEN_TIME);
        LocalDateTime dayLastStart = date.atTime(LAST_START_TIME);

        List<FreeGap> gaps = new ArrayList<>();
        LocalDateTime cursor = dayOpen;
        for (Showtime s : existing) {
            if (s.getStartTime().isAfter(cursor)) {
                gaps.add(new FreeGap(cursor, s.getStartTime()));
            }
            if (s.getEndTime().isAfter(cursor)) {
                // Suất kế tiếp không được bắt đầu ở phút lẻ — làm tròn lên bội số 5 gần nhất
                // (VD: kết thúc + đệm = 9:28 -> suất mới sớm nhất là 9:30)
                cursor = roundUpToNext5Minutes(s.getEndTime());
            }
        }
        if (cursor.isBefore(dayLastStart)) {
            gaps.add(new FreeGap(cursor, dayLastStart.plusMinutes(1)));
        }
        return gaps;
    }

    private LocalDateTime roundUpToNext5Minutes(LocalDateTime dt) {
        int minute = dt.getMinute();
        int remainder = minute % 5;
        if (remainder == 0 && dt.getSecond() == 0 && dt.getNano() == 0) {
            return dt;
        }
        int minutesToAdd = (remainder == 0) ? 5 : (5 - remainder);
        return dt.plusMinutes(minutesToAdd).withSecond(0).withNano(0);
    }

    private int estimateTotalCapacity(List<Room> rooms, LocalDate date) {
        int freeSlotEstimate = 0;
        int existingCount = 0;
        for (Room room : rooms) {
            long freeMinutes = computeFreeGaps(room, date).stream().mapToLong(FreeGap::minutes).sum();
            freeSlotEstimate += (int) (freeMinutes / AVG_BLOCK_MINUTES);
            existingCount += showtimeService.findByRoomAndDate(room.getId(), date).size();
        }
        return freeSlotEstimate + existingCount;
    }

    private SlotType preferredSlotTypeForGroup(Byte group) {
        return switch (group) {
            case 1 -> SlotType.PRIME;
            case 2 -> SlotType.NORMAL;
            default -> SlotType.LOW;
        };
    }

    private double defaultQuotaPercent(Byte group) {
        return switch (group) {
            case 1 -> 55.0;
            case 2 -> 32.0;
            default -> 13.0;
        };
    }

    private void logResult(LocalDate date, Movie movie, ScheduleResult result, boolean degraded) {
        AutoScheduleLog entry = AutoScheduleLog.builder()
                .runDate(date)
                .movie(movie)
                .result(result)
                .isDegraded(degraded)
                .build();
        autoScheduleLogRepository.save(entry);
    }
}