package com.cinema.booking.dto;

import com.cinema.booking.model.enums.UserRole;
import jakarta.validation.constraints.*;
import lombok.Data;

@Data
public class EmployeeSaveRequest {

    private Integer id;

    @NotBlank(message = "Vui lòng nhập email")
    @Email(message = "Email không đúng định dạng")
    @Size(max = 100, message = "Email tối đa 100 ký tự")
    private String email;

    // Để trống khi sửa tài khoản = giữ mật khẩu cũ; khi tạo mới controller yêu cầu
    // bắt buộc nhập.
    @Pattern(regexp = "^$|^.{6,72}$", message = "Mật khẩu phải từ 6 đến 72 ký tự")
    private String password;

    @NotBlank(message = "Vui lòng nhập họ tên")
    @Size(max = 100, message = "Họ tên tối đa 100 ký tự")
    private String fullName;

    @Pattern(regexp = "^$|^[0-9]{9,11}$", message = "Số điện thoại phải gồm 9–11 chữ số")
    private String phone;

    /** Vai trò: STAFF hoặc ADMIN (mặc định STAFF nếu không chọn). */
    private UserRole role;

    /** Trạng thái hoạt động: true = hoạt động, false = khóa. */
    private Boolean isActive;
}