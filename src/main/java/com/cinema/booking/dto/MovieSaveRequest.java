package com.cinema.booking.dto;

import jakarta.validation.constraints.*;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;

@Data
public class MovieSaveRequest {

    private Integer id;

    @NotBlank(message = "Vui lòng nhập tên phim")
    @Size(max = 200, message = "Tên phim tối đa 200 ký tự")
    private String title;

    @Size(max = 4000, message = "Mô tả tối đa 4000 ký tự")
    private String description;

    @Size(max = 100, message = "Thể loại tối đa 100 ký tự")
    private String genre;

    @NotNull(message = "Vui lòng nhập thời lượng phim")
    @Min(value = 1, message = "Thời lượng phải lớn hơn 0 phút")
    @Max(value = 600, message = "Thời lượng tối đa 600 phút")
    private Short duration;

    @Size(max = 150, message = "Tên đạo diễn tối đa 150 ký tự")
    private String director;

    @Size(max = 500, message = "Danh sách diễn viên tối đa 500 ký tự")
    private String actors;

    /** Poster tải lên (JPG, PNG, tối đa 10 MB); khi sửa phim để trống = giữ poster hiện tại. */
    private MultipartFile poster;

    @Size(max = 500, message = "Đường dẫn trailer tối đa 500 ký tự")
    private String trailerUrl;

    @NotNull(message = "Vui lòng chọn ngày khởi chiếu")
    private LocalDate releaseDate;

    private LocalDate endDate;

    @NotBlank(message = "Vui lòng chọn độ tuổi")
    @Size(max = 10, message = "Nhãn độ tuổi tối đa 10 ký tự")
    private String ageRating;
}