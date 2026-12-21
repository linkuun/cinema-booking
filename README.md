# Cinema Booking System

Hệ thống đặt vé xem phim trực tuyến và bán vé tại quầy, xây dựng bằng Spring Boot. Hệ thống có 3 vai trò: **ADMIN**, **STAFF** (nhân viên), **CUSTOMER** (khách hàng). Mã nguồn được làm theo tài liệu đặc tả yêu cầu phần mềm (SRS) phiên bản 1.2.

## Chức năng chính

**Khách hàng**
- Đăng ký, đăng nhập, cập nhật hồ sơ (số điện thoại không bắt buộc, nếu nhập thì 9–11 chữ số và không trùng)
- Xem phim, lịch chiếu, bảng giá vé
- Chọn ghế và đặt vé trực tuyến, thanh toán bằng QR chuyển khoản qua **payOS**
- Xem **Lịch sử đặt vé**, thanh toán lại đơn đang chờ, xem vé, đặt lại

**Nhân viên**
- Bán vé tại quầy (tiền mặt hoặc thẻ), in vé khổ 80 mm cho máy in nhiệt
- Soát vé, check-in theo đơn và in vé

**Quản trị viên**
- Quản lý tài khoản nhân viên (vai trò, khóa/mở tài khoản)
- Quản lý phim: thêm, sửa, xóa mềm, tải poster (JPG/PNG, tối đa 10 MB), xem lịch sử nhóm phim
- Quản lý giá vé, khung giờ chiếu, ngày lễ
- Quản lý lịch chiếu: thêm thủ công, tự động xếp lịch, tự động đổi nhóm phim theo tỷ lệ lấp đầy
- Dashboard: doanh thu, vé bán, tỷ lệ lấp đầy, hiệu suất theo phim, phòng và khung giờ
- Xem nhật ký hệ thống

Một số quy ước nghiệp vụ: mỗi phòng có 77 ghế (hàng A–G mỗi hàng 10 ghế, hàng H có 7 ghế đôi, ghế đôi tính là một ghế); không có chức năng hủy hoặc hoàn vé sau khi thanh toán; chỉ nhân viên bán vé tại quầy.

## Công nghệ

- Java 17, Spring Boot 3.4.3
- Spring MVC, Thymeleaf, Spring Security (mật khẩu BCrypt)
- Spring Data JPA, SQL Server (H2 chỉ dùng cho kiểm thử)
- Cổng thanh toán payOS
- Maven Wrapper (`mvnw`)

## Cấu trúc thư mục

```
src/main/java/com/cinema/booking   controller, service, repository, model, dto, scheduler, config
src/main/resources                 templates (Thymeleaf), static (css, js, images), application*.properties
src/test                           kiểm thử
database                           schema.sql, seed.sql và các script migration
```

## Cài đặt và chạy

### 1. Yêu cầu
- JDK 17 trở lên
- SQL Server và SQL Server Management Studio (SSMS)

### 2. Tạo cơ sở dữ liệu
1. Mở `database/schema.sql` trong SSMS và chạy: tạo database `CinemaBookingDB` và các bảng.
2. Chạy tiếp `database/seed.sql` để có dữ liệu mẫu.

Cơ sở dữ liệu đã có dữ liệu cũ: không chạy hai file trên, chạy `database/migration_align_srs_1_2.sql` (sao lưu trước).

### 3. Cấu hình kết nối
Mặc định (`src/main/resources/application-dev.properties`): `localhost:1433`, user `sa`, mật khẩu `123456`. Đổi mật khẩu bằng biến môi trường `DB_PASSWORD` nếu khác.

### 4. Thanh toán payOS
Các khóa payOS **không** nằm trong mã nguồn. Đặt bằng biến môi trường trước khi chạy:

```
PAYOS_CLIENT_ID
PAYOS_API_KEY
PAYOS_CHECKSUM_KEY
```

payOS không có môi trường thử nghiệm. Khi chưa có khóa, đặt `PAYMENT_MOCK_ENABLED=true` để thử luồng đặt vé; bán vé tại quầy hoạt động bình thường không cần khóa.

### 5. Poster phim
Poster do Admin tải lên lưu trong thư mục `./uploads/posters` (không đưa lên git). Đổi nơi lưu bằng biến môi trường `POSTER_UPLOAD_DIR`.

### 6. Chạy ứng dụng

```
# Windows
.\mvnw.cmd spring-boot:run

# Mac / Linux
./mvnw spring-boot:run
```

Mở trình duyệt: <http://localhost:8083>

### 7. Tài khoản mẫu (từ `seed.sql`, mật khẩu `123456`)

| Vai trò | Email |
|---|---|
| Quản trị viên | admin@cinema.com |
| Nhân viên | staff@cinema.com |
| Khách hàng | user1@cinema.com (đến user20@cinema.com) |

### 8. Chạy kiểm thử

```
.\mvnw.cmd clean test
```