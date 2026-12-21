package com.cinema.booking.controller;

import com.cinema.booking.model.*;
import com.cinema.booking.model.enums.*;
import com.cinema.booking.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import com.cinema.booking.dto.MovieSaveRequest;
import com.cinema.booking.dto.EmployeeSaveRequest;
import jakarta.validation.Valid;
import org.springframework.validation.BindingResult;
import java.time.*;
import java.util.List;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminController {

    private final MovieService movieService;
    private final RoomService roomService;
    private final ShowtimeService showtimeService;
    private final OrderService orderService;
    private final UserService userService;
    private final PosterStorageService posterStorageService;
    private final com.cinema.booking.repository.AuditLogRepository auditLogRepository;

    private final com.cinema.booking.repository.OrderRepository orderRepository;
    private final com.cinema.booking.repository.TicketRepository ticketRepository;
    private final com.cinema.booking.repository.SeatRepository seatRepository;
    private final com.cinema.booking.service.DashboardService dashboardService;
    private final AutoSchedulingService autoSchedulingService;
    private final com.cinema.booking.repository.AutoScheduleLogRepository autoScheduleLogRepository;

    @GetMapping("/dashboard")
    public String dashboard(
            @RequestParam(required = false, defaultValue = "revenue") String sortBy,
            @RequestParam(required = false, defaultValue = "desc") String order,
            Model model) {
        model.addAttribute("stats", dashboardService.getTodayStats());
        model.addAttribute("moviePerformance", dashboardService.getMoviePerformance(sortBy, order));
        model.addAttribute("currentSortBy", sortBy);
        model.addAttribute("currentOrder", order);
        model.addAttribute("nextOrder", "asc".equals(order) ? "desc" : "asc");
        model.addAttribute("roomOccupancy", dashboardService.getRoomOccupancyLast7Days());
        model.addAttribute("slotTypeOccupancy", dashboardService.getSlotTypeOccupancyLast7Days());
        model.addAttribute("totalMovies", movieService.count());

        java.math.BigDecimal totalRev = orderRepository.sumTotalRevenue();
        model.addAttribute("totalRevenue", totalRev != null ? totalRev : 0);

        java.time.LocalDateTime startOfDay = java.time.LocalDate.now().atStartOfDay();
        java.time.LocalDateTime endOfDay = java.time.LocalDate.now().atTime(java.time.LocalTime.MAX);

        java.math.BigDecimal todayRev = orderRepository.sumRevenueBetween(startOfDay, endOfDay);
        model.addAttribute("todayRevenue", todayRev != null ? todayRev : 0);

        Long todayBookings = orderRepository.countPaidOrdersBetween(startOfDay, endOfDay);
        model.addAttribute("todayBookings", todayBookings != null ? todayBookings : 0);

        model.addAttribute("totalCustomers", userService.countByRole(UserRole.CUSTOMER));
        model.addAttribute("screens", roomService.findAll());
        model.addAttribute("recentBookings", List.of());

        model.addAttribute("moviesEndingSoon", dashboardService.getMoviesEndingSoon());
        model.addAttribute("lowOccupancyShowtimes", dashboardService.getLowOccupancyUpcomingShowtimes());
        model.addAttribute("revenueLast7Days", dashboardService.getRevenueLast7Days());

        return "admin/dashboard";
    }

    @GetMapping("/movies")
    public String movies(@RequestParam(required = false) String q,
            @RequestParam(required = false) Byte group,
            Model model) {
        model.addAttribute("movies", movieService.search(q, group, false));
        model.addAttribute("q", q);
        model.addAttribute("group", group);
        model.addAttribute("endingSoonMap", dashboardService.getDaysRemainingMapForShowingMovies());
        return "admin/movies";
    }

    @GetMapping("/movies/ended")
    public String moviesEnded(@RequestParam(required = false) String q,
            @RequestParam(required = false) Byte group,
            Model model) {
        model.addAttribute("movies", movieService.search(q, group, true));
        model.addAttribute("q", q);
        model.addAttribute("group", group);
        return "admin/movies-ended";
    }

    public String manageMovies(Model model) {
        model.addAttribute("movies", movieService.findAll());
        return "admin/movies";
    }

    @PostMapping("/movies/save")
    public String saveMovie(@Valid @ModelAttribute MovieSaveRequest form,
            BindingResult bindingResult,
            java.security.Principal principal,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute("error", bindingResult.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/admin/movies";
        }

        Integer id = form.getId();
        Movie movie = id != null ? movieService.findById(id).orElse(new Movie()) : new Movie();
        String oldPosterUrl = movie.getPosterUrl();

        // Poster: tải tệp (JPG/PNG, tối đa 10 MB). Thêm mới bắt buộc chọn tệp; khi sửa để trống = giữ poster hiện tại.
        String newPosterUrl = null;
        try {
            if (form.getPoster() != null && !form.getPoster().isEmpty()) {
                newPosterUrl = posterStorageService.store(form.getPoster());
            } else if (movie.getId() == null) {
                throw new IllegalArgumentException("Vui lòng chọn tệp poster");
            }
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/movies";
        }
        movie.setTitle(form.getTitle());
        movie.setDescription(form.getDescription());
        movie.setGenre(form.getGenre());
        movie.setDuration(form.getDuration());
        movie.setDirector(form.getDirector());
        movie.setCastMembers(form.getActors());
        if (newPosterUrl != null) {
            movie.setPosterUrl(newPosterUrl);
        } else if (movie.getPosterUrl() == null || movie.getPosterUrl().isBlank()) {
            movie.setPosterUrl(PosterStorageService.DEFAULT_POSTER_URL); // ảnh giữ chỗ cho phim chưa có poster
        }
        movie.setTrailerUrl(form.getTrailerUrl());
        movie.setReleaseDate(form.getReleaseDate());
        movie.setEndDate(form.getEndDate());
        movie.setAgeRating(form.getAgeRating() != null ? form.getAgeRating() : "P");

        try {
            movieService.saveMovieWithHistory(movie);
        } catch (RuntimeException e) {
            posterStorageService.deleteQuietly(newPosterUrl); // không để lại tệp mồ côi khi lưu thất bại
            throw e;
        }
        if (newPosterUrl != null) {
            posterStorageService.deleteQuietly(oldPosterUrl); // poster cũ do hệ thống lưu thì xóa
        }

        redirectAttributes.addFlashAttribute("success", "Đã lưu phim thành công!");
        return "redirect:/admin/movies";
    }

    @PostMapping("/movies/delete/{id}")
    public String deleteMovie(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        movieService.delete(id);
        redirectAttributes.addFlashAttribute("success", "Đã xóa phim!");
        return "redirect:/admin/movies";
    }

    @GetMapping("/movies/{id}/history")
    @ResponseBody
    public org.springframework.http.ResponseEntity<?> getMovieHistory(@PathVariable Integer id) {
        List<MovieGroupHistory> history = movieService.getGroupHistory(id);
        List<java.util.Map<String, Object>> response = history.stream().map(h -> {
            java.util.Map<String, Object> map = new java.util.HashMap<>();
            map.put("previousGroup", h.getPreviousGroup());
            map.put("newGroup", h.getMovieGroup());
            map.put("changedAt", h.getChangedAt());
            map.put("reason", MovieService.describeChangeReason(h.getChangeReason(), h.getPreviousGroup(), h.getMovieGroup()));
            map.put("occupancy", h.getOccupancySnapshot());
            map.put("changedBy", h.getChangedByUser() != null ? h.getChangedByUser().getFullName() : "Hệ thống");
            return map;
        }).collect(Collectors.toList());
        return org.springframework.http.ResponseEntity.ok(response);
    }

    @GetMapping("/showtimes")
    public String manageShowtimes(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            Model model) {
        LocalDate selectedDate = (date != null) ? date : LocalDate.now();
        model.addAttribute("selectedDate", selectedDate);
        model.addAttribute("prevDate", selectedDate.minusDays(1));
        model.addAttribute("nextDate", selectedDate.plusDays(1));
        model.addAttribute("movies", movieService.findAll());
        model.addAttribute("screens", roomService.findAll());

        List<Showtime> showtimes = showtimeService.findAllByDate(selectedDate);
        for (Showtime st : showtimes) {
            long totalSeats = seatRepository.countByRoomId(st.getRoom().getId());
            long booked = ticketRepository.countByShowtimeIdAndStatusNot(st.getId(),
                    com.cinema.booking.model.enums.TicketStatus.CANCELLED);
            double rate = totalSeats > 0 ? (double) booked / totalSeats * 100 : 0;
            st.setTotalSeats((int) totalSeats);
            st.setAvailableSeats((int) (totalSeats - booked));
        }
        model.addAttribute("showtimes", showtimes);

        boolean alreadyAutoScheduled = !autoScheduleLogRepository.findByRunDateOrderByIdDesc(selectedDate).isEmpty();
        model.addAttribute("alreadyAutoScheduled", alreadyAutoScheduled);

        return "admin/showtimes";
    }

    @PostMapping("/showtimes/auto-schedule")
    public String triggerAutoSchedule(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            RedirectAttributes redirectAttributes) {
        try {
            List<LocalDate> done = new java.util.ArrayList<>();
            List<LocalDate> skipped = new java.util.ArrayList<>();
            for (int i = 0; i < 7; i++) {
                LocalDate day = date.plusDays(i);
                // Ngày đã có log auto-schedule được coi là đã xếp (BR-36): bỏ qua
                if (!autoScheduleLogRepository.findByRunDateOrderByIdDesc(day).isEmpty()) {
                    skipped.add(day);
                    continue;
                }
                autoSchedulingService.autoScheduleForDate(day);
                done.add(day);
            }
            if (done.isEmpty()) {
                redirectAttributes.addFlashAttribute("error",
                        "Cả 7 ngày từ " + date + " đến " + date.plusDays(6) + " đã được xếp lịch trước đó.");
            } else {
                String msg = "Đã xếp lịch cho " + done.size() + " ngày.";
                if (!skipped.isEmpty()) {
                    msg += " Bỏ qua " + skipped.size() + " ngày đã xếp: " + skipped + ".";
                }
                redirectAttributes.addFlashAttribute("success", msg);
            }
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", "Auto-schedule lỗi: " + e.getMessage());
        }
        return "redirect:/admin/showtimes?date=" + date;
    }

    @PostMapping("/showtimes/save")
    public String saveShowtime(@RequestParam Integer movieId,
            @RequestParam Integer roomId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate showDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime startTime,
            RedirectAttributes redirectAttributes) {
        try {
            Movie movie = movieService.findById(movieId)
                    .orElseThrow(() -> new RuntimeException("Phim không tồn tại!"));
            Room room = roomService.findById(roomId)
                    .orElseThrow(() -> new RuntimeException("Phòng không tồn tại!"));

            LocalDateTime startDateTime = LocalDateTime.of(showDate, startTime);

            Showtime showtime = Showtime.builder()
                    .movie(movie)
                    .room(room)
                    .startTime(startDateTime)
                    .status(ShowtimeStatus.SCHEDULED)
                    .isDegradedSlot(false)
                    .build();

            showtimeService.save(showtime);

            redirectAttributes.addFlashAttribute("success", "Đã thêm suất chiếu thành công!");
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/showtimes?date=" + showDate;
    }

    @PostMapping("/showtimes/delete/{id}")
    public String deleteShowtime(@PathVariable Integer id,
            @RequestParam(required = false) String returnDate,
            RedirectAttributes redirectAttributes) {
        try {
            showtimeService.delete(id);
            redirectAttributes.addFlashAttribute("success", "Đã xóa suất chiếu!");
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/showtimes" + (returnDate != null ? "?date=" + returnDate : "");
    }

    @PostMapping("/showtimes/auto-schedule-day")
    public String triggerAutoScheduleDay(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            RedirectAttributes redirectAttributes) {
        boolean alreadyRun = !autoScheduleLogRepository.findByRunDateOrderByIdDesc(date).isEmpty();
        if (alreadyRun) {
            redirectAttributes.addFlashAttribute("error", "Ngày " + date + " đã chạy Auto-Schedule rồi.");
        } else {
            try {
                autoSchedulingService.autoScheduleForDate(date);
                redirectAttributes.addFlashAttribute("success", "Đã chạy Auto-Schedule cho ngày " + date + ".");
            } catch (RuntimeException e) {
                redirectAttributes.addFlashAttribute("error", "Auto-schedule lỗi: " + e.getMessage());
            }
        }
        return "redirect:/admin/showtimes?date=" + date;
    }

    @GetMapping("/employees")
    public String manageEmployees(@RequestParam(required = false) String keyword, Model model) {
        model.addAttribute("employees", userService.findAccounts(List.of(UserRole.ADMIN, UserRole.STAFF), keyword));
        model.addAttribute("keyword", keyword);
        return "admin/employees";
    }

    @PostMapping("/employees/save")
    public String saveEmployee(@Valid @ModelAttribute EmployeeSaveRequest form,
            BindingResult bindingResult,
            java.security.Principal principal,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute("error", bindingResult.getAllErrors().get(0).getDefaultMessage());
            form.setPassword(null);
            redirectAttributes.addFlashAttribute("empForm", form);
            return "redirect:/admin/employees";
        }
        try {
            // Vai trò chỉ được là STAFF hoặc ADMIN (mặc định STAFF); trạng thái mặc định là hoạt động.
            UserRole role = form.getRole() != null ? form.getRole() : UserRole.STAFF;
            if (role != UserRole.STAFF && role != UserRole.ADMIN) {
                throw new RuntimeException("Vai trò không hợp lệ!");
            }
            boolean active = form.getIsActive() == null || form.getIsActive();
            if (form.getId() != null) {
                // Không cho Admin tự khóa hoặc tự hạ quyền tài khoản đang đăng nhập (tránh mất quyền quản trị).
                com.cinema.booking.model.User target = userService.findById(form.getId()).orElse(null);
                if (target != null && principal != null && target.getEmail().equalsIgnoreCase(principal.getName())
                        && (role != UserRole.ADMIN || !active)) {
                    throw new RuntimeException("Không thể khóa hoặc hạ quyền tài khoản đang đăng nhập!");
                }
                userService.updateEmployeeAccount(form.getId(), form.getEmail(), form.getPassword(), form.getFullName(),
                        form.getPhone(), role, active);
                redirectAttributes.addFlashAttribute("success", "Đã cập nhật nhân viên thành công!");
            } else {
                if (form.getPassword() == null || form.getPassword().isBlank()) {
                    throw new RuntimeException("Mật khẩu không được để trống khi tạo mới!");
                }
                userService.createEmployee(form.getEmail(), form.getPassword(), form.getFullName(), form.getPhone(),
                        role, active);
                redirectAttributes.addFlashAttribute("success", "Đã thêm nhân viên thành công!");
            }
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            // Giữ nguyên dữ liệu đã nhập (trừ mật khẩu) để Admin sửa lại
            form.setPassword(null);
            redirectAttributes.addFlashAttribute("empForm", form);
        }
        return "redirect:/admin/employees";
    }

    @GetMapping("/auditlogs")
    public String viewAuditLogs(Model model) {
        model.addAttribute("logs", auditLogRepository.findAllByOrderByCreatedAtDesc());
        return "admin/auditlogs";
    }
}
