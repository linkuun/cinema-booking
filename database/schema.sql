SET QUOTED_IDENTIFIER ON;
SET ARITHABORT ON;
/* ============================================================
   CINEMA BOOKING - DATABASE SCRIPT (SQL Server)
   Thứ tự chạy: từ trên xuống dưới, không đảo thứ tự
   ============================================================ */

/* ============================================================
   BƯỚC 0 — TẠO DATABASE
   ============================================================ */
IF DB_ID('CinemaBookingDB') IS NULL
BEGIN
    CREATE DATABASE CinemaBookingDB;
END
GO

USE CinemaBookingDB;
GO

/* ============================================================
   BƯỚC 1 — BẢNG CẤU HÌNH / TRA CỨU (không phụ thuộc bảng nào)
   ============================================================ */

-- 1.1 SYSTEM_CONFIG (singleton — chỉ 1 dòng duy nhất)
CREATE TABLE system_config (
    id TINYINT NOT NULL,
    min_guaranteed_run_days INT NOT NULL DEFAULT 14,
    downgrade_n1_to_n2 DECIMAL(5,2) NOT NULL DEFAULT 15.00,
    downgrade_n2_to_n3 DECIMAL(5,2) NOT NULL DEFAULT 10.00,
    downgrade_n3_to_end DECIMAL(5,2) NOT NULL DEFAULT 5.00,
    upgrade_n2_to_n1 DECIMAL(5,2) NOT NULL DEFAULT 25.00,
    upgrade_n3_to_n2 DECIMAL(5,2) NOT NULL DEFAULT 20.00,
    max_run_days_group1 INT NOT NULL DEFAULT 90,
    max_run_days_group2 INT NOT NULL DEFAULT 60,
    max_run_days_group3 INT NOT NULL DEFAULT 30,
    max_room_share_percentage DECIMAL(5,2) NOT NULL DEFAULT 60.00,
    scheduling_window_days INT NOT NULL DEFAULT 7,
    seat_hold_duration_minutes INT NOT NULL DEFAULT 5,
    payment_processing_timeout_minutes INT NOT NULL DEFAULT 10,
    payment_gateway_timeout_seconds INT NOT NULL DEFAULT 30,
    auto_schedule_last_processed_date DATE NULL,
    updated_at DATETIME2 NOT NULL DEFAULT GETDATE(),
    CONSTRAINT PK_system_config PRIMARY KEY (id),
    CONSTRAINT CK_system_config_singleton CHECK (id = 1)
);
GO

-- 1.2 HOLIDAYS
CREATE TABLE holidays (
    id INT IDENTITY(1,1) NOT NULL,
    holiday_date DATE NOT NULL,
    description NVARCHAR(100) NULL,
    CONSTRAINT PK_holidays PRIMARY KEY (id),
    CONSTRAINT UQ_holidays_date UNIQUE (holiday_date)
);
GO

-- 1.3 TIME_SLOT_CONFIGS
CREATE TABLE time_slot_configs (
    id INT IDENTITY(1,1) NOT NULL,
    day_type VARCHAR(20) NOT NULL,
    slot_type VARCHAR(10) NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    CONSTRAINT PK_time_slot_configs PRIMARY KEY (id),
    CONSTRAINT CK_tsc_day_type CHECK (day_type IN ('WEEKDAY','WEEKEND')),
    CONSTRAINT CK_tsc_slot_type CHECK (slot_type IN ('PRIME','NORMAL','LOW')),
    CONSTRAINT UQ_tsc_day_slot UNIQUE (day_type, slot_type)
);
GO

-- 1.4 GROUP_QUOTA_CONFIGS
CREATE TABLE group_quota_configs (
    movie_group TINYINT NOT NULL,
    quota_percentage DECIMAL(5,2) NOT NULL,
    CONSTRAINT PK_group_quota_configs PRIMARY KEY (movie_group),
    CONSTRAINT CK_gqc_group CHECK (movie_group IN (1,2,3))
);
GO

/* ============================================================
   BƯỚC 2 — BẢNG CỐT LÕI (chưa phụ thuộc lẫn nhau)
   ============================================================ */

-- 2.1 USERS
CREATE TABLE users (
    id INT IDENTITY(1,1) NOT NULL,
    email VARCHAR(255) NOT NULL,
    phone VARCHAR(20) NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name NVARCHAR(150) NOT NULL,
    role VARCHAR(20) NOT NULL,
    is_active BIT NOT NULL DEFAULT 1,
    created_at DATETIME2 NOT NULL DEFAULT GETDATE(),
    CONSTRAINT PK_users PRIMARY KEY (id),
    CONSTRAINT CK_users_role CHECK (role IN ('ADMIN','STAFF','CUSTOMER')),
    CONSTRAINT UQ_users_email UNIQUE (email)
);
GO

-- Filtered UNIQUE cho phone: cho phép NHIỀU dòng NULL, nhưng nếu có giá trị thì phải duy nhất
CREATE UNIQUE INDEX UQ_users_phone ON users(phone) WHERE phone IS NOT NULL;
GO

-- 2.2 MOVIES (đã đổi cast -> cast_members, xem lý do ở phần giải thích)
CREATE TABLE movies (
    id INT IDENTITY(1,1) NOT NULL,
    title NVARCHAR(255) NOT NULL,
    duration SMALLINT NOT NULL,
    description NVARCHAR(MAX) NULL,
    trailer_url VARCHAR(500) NULL,
    poster_url VARCHAR(500) NOT NULL,
    director NVARCHAR(150) NULL,
    cast_members NVARCHAR(500) NULL,
    genre NVARCHAR(200) NULL,
    language NVARCHAR(100) NULL,
    age_rating NVARCHAR(10) NOT NULL,
    release_date DATE NOT NULL,
    end_date DATE NULL,
    movie_group TINYINT NOT NULL DEFAULT 1,
    last_group_evaluation_date DATE NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'UPCOMING',
    created_at DATETIME2 NOT NULL DEFAULT GETDATE(),
    CONSTRAINT PK_movies PRIMARY KEY (id),
    CONSTRAINT CK_movies_duration CHECK (duration > 0),
    CONSTRAINT CK_movies_group CHECK (movie_group IN (1,2,3)),
    CONSTRAINT CK_movies_status CHECK (status IN ('UPCOMING','SHOWING','ENDED'))
);
GO

-- 2.3 ROOMS
CREATE TABLE rooms (
    id INT IDENTITY(1,1) NOT NULL,
    name NVARCHAR(50) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT PK_rooms PRIMARY KEY (id),
    CONSTRAINT CK_rooms_status CHECK (status IN ('ACTIVE','MAINTENANCE')),
    CONSTRAINT UQ_rooms_name UNIQUE (name)
);
GO

/* ============================================================
   BƯỚC 3 — BẢNG PHỤ THUỘC CẤP 1
   ============================================================ */

-- 3.1 MOVIE_GROUP_HISTORY
CREATE TABLE movie_group_history (
    id INT IDENTITY(1,1) NOT NULL,
    movie_id INT NOT NULL,
    previous_group TINYINT NULL,
    movie_group TINYINT NULL,
    occupancy_snapshot DECIMAL(5,2) NULL,
    change_reason VARCHAR(30) NOT NULL,
    week_start DATE NULL,
    changed_by_user_id INT NULL,
    changed_at DATETIME2 NOT NULL DEFAULT GETDATE(),
    CONSTRAINT PK_movie_group_history PRIMARY KEY (id),
    CONSTRAINT FK_mgh_movie FOREIGN KEY (movie_id) REFERENCES movies(id) ON DELETE CASCADE,
    CONSTRAINT FK_mgh_changed_by FOREIGN KEY (changed_by_user_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT CK_mgh_group CHECK (movie_group IS NULL OR movie_group IN (1,2,3)),
    CONSTRAINT CK_mgh_occupancy CHECK (occupancy_snapshot IS NULL OR occupancy_snapshot BETWEEN 0 AND 100),
    CONSTRAINT CK_mgh_reason CHECK (change_reason IN ('AUTO_WEEKLY','AUTO_OCCUPANCY','AUTO_END','MANUAL_OVERRIDE','MANUAL_END'))
);
GO

-- Chống cron chạy trùng: 1 phim chỉ có đúng 1 lần đánh giá tự động / 1 tuần
CREATE UNIQUE INDEX UQ_mgh_auto_weekly ON movie_group_history(movie_id, week_start)
    WHERE change_reason IN ('AUTO_WEEKLY','AUTO_OCCUPANCY','AUTO_END');
GO

-- 3.2 SEATS
CREATE TABLE seats (
    id INT IDENTITY(1,1) NOT NULL,
    room_id INT NOT NULL,
    seat_code VARCHAR(10) NOT NULL,
    row_label CHAR(2) NOT NULL,
    col_label TINYINT NOT NULL,
    seat_type VARCHAR(20) NOT NULL,
    CONSTRAINT PK_seats PRIMARY KEY (id),
    CONSTRAINT FK_seats_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE CASCADE,
    CONSTRAINT CK_seats_type CHECK (seat_type IN ('NORMAL','VIP','COUPLE')),
    CONSTRAINT CK_seats_col CHECK (col_label > 0),
    CONSTRAINT UQ_seats_room_code UNIQUE (room_id, seat_code)
);
GO

-- 3.3 SHOWTIMES
CREATE TABLE showtimes (
    id INT IDENTITY(1,1) NOT NULL,
    movie_id INT NOT NULL,
    room_id INT NOT NULL,
    start_time DATETIME2 NOT NULL,
    end_time DATETIME2 NOT NULL,
    slot_type VARCHAR(10) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED',
    is_degraded_slot BIT NOT NULL DEFAULT 0,
    CONSTRAINT PK_showtimes PRIMARY KEY (id),
    CONSTRAINT FK_showtimes_movie FOREIGN KEY (movie_id) REFERENCES movies(id) ON DELETE NO ACTION,
    CONSTRAINT FK_showtimes_room FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE NO ACTION,
    CONSTRAINT CK_showtimes_time CHECK (start_time < end_time),
    CONSTRAINT CK_showtimes_slot CHECK (slot_type IN ('PRIME','NORMAL','LOW')),
    CONSTRAINT CK_showtimes_status CHECK (status IN ('SCHEDULED','CANCELLED'))
);
GO

-- Index hỗ trợ query kiểm tra overlap (xử lý ở tầng code, xem callout)
CREATE INDEX IX_showtimes_room_time ON showtimes(room_id, start_time, end_time);
GO

-- 3.4 PRICE_CONFIGS
CREATE TABLE price_configs (
    id INT IDENTITY(1,1) NOT NULL,
    seat_type VARCHAR(20) NOT NULL,
    day_type VARCHAR(20) NOT NULL,
    price DECIMAL(12,0) NOT NULL,
    effective_from DATETIME2 NOT NULL,
    CONSTRAINT PK_price_configs PRIMARY KEY (id),
    CONSTRAINT CK_pc_seat_type CHECK (seat_type IN ('NORMAL','VIP','COUPLE')),
    CONSTRAINT CK_pc_day_type CHECK (day_type IN ('WEEKDAY','WEEKEND','HOLIDAY')),
    CONSTRAINT CK_pc_price CHECK (price > 0),
    CONSTRAINT UQ_pc_combo UNIQUE (seat_type, day_type, effective_from)
);
GO

/* ============================================================
   BƯỚC 4 — BẢNG GIAO DỊCH
   ============================================================ */

-- 4.1 SEAT_HOLDS
CREATE TABLE seat_holds (
    id INT IDENTITY(1,1) NOT NULL,
    showtime_id INT NOT NULL,
    seat_id INT NOT NULL,
    held_by_user_id INT NOT NULL,
    expires_at DATETIME2 NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'HOLDING',
    created_at DATETIME2 NOT NULL DEFAULT GETDATE(),
    CONSTRAINT PK_seat_holds PRIMARY KEY (id),
    CONSTRAINT FK_sh_showtime FOREIGN KEY (showtime_id) REFERENCES showtimes(id) ON DELETE NO ACTION,
    CONSTRAINT FK_sh_seat FOREIGN KEY (seat_id) REFERENCES seats(id) ON DELETE NO ACTION,
    CONSTRAINT FK_sh_user FOREIGN KEY (held_by_user_id) REFERENCES users(id) ON DELETE NO ACTION,
    CONSTRAINT CK_sh_status CHECK (status IN ('HOLDING','PROCESSING_PAYMENT','RELEASED','CONVERTED'))
);
GO

-- CHONG RACE CONDITION #1 (xem callout trong file Word)
CREATE UNIQUE INDEX UQ_seat_holds_active ON seat_holds(showtime_id, seat_id)
    WHERE status IN ('HOLDING','PROCESSING_PAYMENT');
GO

-- Index hỗ trợ cron UC22 quét ghế hết hạn nhanh
CREATE INDEX IX_seat_holds_expires ON seat_holds(status, expires_at);
GO

-- 4.2 ORDERS
CREATE TABLE orders (
    id INT IDENTITY(1,1) NOT NULL,
    customer_id INT NULL,
    created_by_staff_id INT NULL,
    booking_code VARCHAR(10) NULL,
    total_amount DECIMAL(12,0) NOT NULL DEFAULT 0,
    payment_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    payment_method VARCHAR(50) NULL,
    created_at DATETIME2 NOT NULL DEFAULT GETDATE(),
    CONSTRAINT PK_orders PRIMARY KEY (id),
    CONSTRAINT FK_orders_customer FOREIGN KEY (customer_id) REFERENCES users(id) ON DELETE NO ACTION,
    CONSTRAINT FK_orders_staff FOREIGN KEY (created_by_staff_id) REFERENCES users(id) ON DELETE NO ACTION,
    CONSTRAINT CK_orders_status CHECK (payment_status IN ('PENDING','PAID','CANCELLED')),
    CONSTRAINT CK_orders_owner CHECK (customer_id IS NOT NULL OR created_by_staff_id IS NOT NULL)
);
GO

-- Cho phép nhiều đơn cùng NULL (đơn cũ trước khi có tính năng này),
-- nhưng đơn nào đã có mã thì không được trùng nhau.
CREATE UNIQUE INDEX UQ_orders_booking_code ON orders(booking_code) WHERE booking_code IS NOT NULL;
GO

-- 4.3 TICKETS
CREATE TABLE tickets (
    id INT IDENTITY(1,1) NOT NULL,
    order_id INT NOT NULL,
    showtime_id INT NOT NULL,
    seat_id INT NOT NULL,
    price_at_purchase DECIMAL(12,0) NOT NULL,
    qr_code VARCHAR(255) NOT NULL, 
    status VARCHAR(20) NOT NULL DEFAULT 'UNUSED',
    checkin_time DATETIME2 NULL,
    checked_in_by_user_id INT NULL,
    CONSTRAINT PK_tickets PRIMARY KEY (id),
    CONSTRAINT FK_tickets_order FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE NO ACTION,
    CONSTRAINT FK_tickets_showtime FOREIGN KEY (showtime_id) REFERENCES showtimes(id) ON DELETE NO ACTION,
    CONSTRAINT FK_tickets_seat FOREIGN KEY (seat_id) REFERENCES seats(id) ON DELETE NO ACTION,
    CONSTRAINT FK_tickets_checkedby FOREIGN KEY (checked_in_by_user_id) REFERENCES users(id) ON DELETE NO ACTION,
    CONSTRAINT CK_tickets_status CHECK (status IN ('UNUSED','USED','CANCELLED')),
    CONSTRAINT UQ_tickets_qr UNIQUE (qr_code)
);
GO

-- CHONG RACE CONDITION #2 (xem callout trong file Word)
CREATE UNIQUE INDEX UQ_tickets_active_seat ON tickets(showtime_id, seat_id)
    WHERE status <> 'CANCELLED';
GO

-- 4.4 PAYMENTS
CREATE TABLE payments (
    id INT IDENTITY(1,1) NOT NULL,
    order_id INT NOT NULL,
    amount DECIMAL(12,0) NOT NULL,
    method VARCHAR(20) NOT NULL,
    transaction_id VARCHAR(100) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    paid_at DATETIME2 NULL,
    created_at DATETIME2 NOT NULL DEFAULT GETDATE(),
    CONSTRAINT PK_payments PRIMARY KEY (id),
    CONSTRAINT FK_payments_order FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE NO ACTION,
    CONSTRAINT CK_payments_method CHECK (method IN ('CASH','CARD','PAYOS')),
    CONSTRAINT CK_payments_status CHECK (status IN ('SUCCESS','FAILED','PENDING'))
);
GO

/* ============================================================
   BƯỚC 5 — BẢNG AUDIT / LOG
   ============================================================ */

-- 5.1 AUDIT_LOGS
CREATE TABLE audit_logs (
    id INT IDENTITY(1,1) NOT NULL,
    user_id INT NOT NULL,
    action VARCHAR(50) NOT NULL,
    entity_name VARCHAR(50) NOT NULL,
    entity_id INT NOT NULL,
    detail NVARCHAR(MAX) NULL,
    created_at DATETIME2 NOT NULL DEFAULT GETDATE(),
    CONSTRAINT PK_audit_logs PRIMARY KEY (id),
    CONSTRAINT FK_audit_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE NO ACTION
);
GO

-- 5.2 AUTO_SCHEDULE_LOGS
CREATE TABLE auto_schedule_logs (
    id INT IDENTITY(1,1) NOT NULL,
    run_date DATE NOT NULL,
    movie_id INT NULL,
    result VARCHAR(20) NOT NULL,
    is_degraded BIT NOT NULL DEFAULT 0,
    created_at DATETIME2 NOT NULL DEFAULT GETDATE(),
    CONSTRAINT PK_auto_schedule_logs PRIMARY KEY (id),
    CONSTRAINT FK_asl_movie FOREIGN KEY (movie_id) REFERENCES movies(id) ON DELETE NO ACTION,
    CONSTRAINT CK_asl_result CHECK (result IN ('SCHEDULED','INSUFFICIENT_SLOT'))
);
GO

/* ============================================================
   BƯỚC 6 — SEED DATA (dữ liệu khởi tạo tối thiểu)
   ============================================================ */

-- 6.1 Cấu hình hệ thống — bắt buộc phải có đúng 1 dòng

