-- ============================================================
-- MIGRATION: đưa cơ sở dữ liệu đang chạy về đúng SRS 1.2 (từ điển dữ liệu 3.1.4, 3.1.5)
-- Chạy trên cơ sở dữ liệu hiện có, trước khi triển khai bản code mới ở cấu hình prod (ddl-auto=validate).
-- Script chạy lại nhiều lần vẫn an toàn (idempotent). Dự án mới tạo từ schema.sql không cần chạy.
-- Nên sao lưu cơ sở dữ liệu trước khi chạy.
-- ============================================================
SET QUOTED_IDENTIFIER ON;
SET ARITHABORT ON;
USE CinemaBookingDB;
GO

-- 1. orders.payment_method (entity Order đã có, schema cũ thiếu)
IF COL_LENGTH('orders', 'payment_method') IS NULL
    ALTER TABLE orders ADD payment_method VARCHAR(50) NULL;
GO

-- 2. system_config.auto_schedule_last_processed_date (entity SystemConfig đã có)
IF COL_LENGTH('system_config', 'auto_schedule_last_processed_date') IS NULL
    ALTER TABLE system_config ADD auto_schedule_last_processed_date DATE NULL;
GO

-- 3. CK_orders_status: bỏ FAILED (đơn FAILED cũ chuyển thành CANCELLED)
UPDATE orders SET payment_status = 'CANCELLED' WHERE payment_status = 'FAILED';
GO
IF EXISTS (SELECT 1 FROM sys.check_constraints WHERE name = 'CK_orders_status' AND parent_object_id = OBJECT_ID('orders'))
    ALTER TABLE orders DROP CONSTRAINT CK_orders_status;
GO
ALTER TABLE orders ADD CONSTRAINT CK_orders_status CHECK (payment_status IN ('PENDING','PAID','CANCELLED'));
GO

-- 4. CK_showtimes_status: bỏ COMPLETED (suất COMPLETED cũ chuyển về SCHEDULED, suất đã chiếu vẫn giữ nguyên dữ liệu vé)
UPDATE showtimes SET status = 'SCHEDULED' WHERE status = 'COMPLETED';
GO
IF EXISTS (SELECT 1 FROM sys.check_constraints WHERE name = 'CK_showtimes_status' AND parent_object_id = OBJECT_ID('showtimes'))
    ALTER TABLE showtimes DROP CONSTRAINT CK_showtimes_status;
GO
ALTER TABLE showtimes ADD CONSTRAINT CK_showtimes_status CHECK (status IN ('SCHEDULED','CANCELLED'));
GO

-- 5. CK_payments_method: bỏ VNPAY, MOMO. Nếu còn dòng dùng hai giá trị này thì KHÔNG đổi, chỉ cảnh báo.
IF EXISTS (SELECT 1 FROM payments WHERE method IN ('VNPAY', 'MOMO'))
BEGIN
    PRINT N'CẢNH BÁO: payments còn dòng method = VNPAY/MOMO. Chưa đổi CK_payments_method; hãy xử lý các dòng này rồi chạy lại script.';
    SELECT id, order_id, method, status, paid_at FROM payments WHERE method IN ('VNPAY', 'MOMO');
END
ELSE
BEGIN
    IF EXISTS (SELECT 1 FROM sys.check_constraints WHERE name = 'CK_payments_method' AND parent_object_id = OBJECT_ID('payments'))
        ALTER TABLE payments DROP CONSTRAINT CK_payments_method;
    ALTER TABLE payments ADD CONSTRAINT CK_payments_method CHECK (method IN ('CASH','CARD','PAYOS'));
END
GO

-- 6. Bảng cancel_requests (chức năng hủy/hoàn vé đã bị loại khỏi hệ thống)
IF OBJECT_ID('cancel_requests', 'U') IS NOT NULL
    DROP TABLE cancel_requests;
GO

-- 7. Ghế: mỗi phòng 77 ghế (hàng H chỉ còn H1-H7), không có ghế bảo trì
-- 7a. Xóa ghế H8-H10 nếu không có vé và không có lượt giữ ghế liên quan
DELETE s FROM seats s
WHERE s.row_label = 'H' AND s.col_label > 7
  AND NOT EXISTS (SELECT 1 FROM tickets t WHERE t.seat_id = s.id)
  AND NOT EXISTS (SELECT 1 FROM seat_holds h WHERE h.seat_id = s.id);
GO
-- 7b. Ghế H8-H10 còn lại (do có vé hoặc lượt giữ ghế) được giữ nguyên, liệt kê để xử lý tay
SELECT r.name AS phong, s.seat_code, s.id AS seat_id
FROM seats s JOIN rooms r ON r.id = s.room_id
WHERE s.row_label = 'H' AND s.col_label > 7;
GO
-- 7c. Ghế đang ở loại MAINTENANCE: hàng H về COUPLE, các hàng khác về NORMAL
IF EXISTS (SELECT 1 FROM sys.check_constraints WHERE name = 'CK_seats_type' AND parent_object_id = OBJECT_ID('seats'))
    ALTER TABLE seats DROP CONSTRAINT CK_seats_type;
GO
UPDATE seats SET seat_type = CASE WHEN row_label = 'H' THEN 'COUPLE' ELSE 'NORMAL' END
WHERE seat_type = 'MAINTENANCE';
GO
ALTER TABLE seats ADD CONSTRAINT CK_seats_type CHECK (seat_type IN ('NORMAL','VIP','COUPLE'));
GO

-- 8. users.phone: chuỗi rỗng chuyển thành NULL; unique có điều kiện (nhiều dòng NULL, giá trị đã nhập không trùng)
UPDATE users SET phone = NULL WHERE phone IS NOT NULL AND LTRIM(RTRIM(phone)) = '';
GO
IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('users') AND name = 'UQ_users_phone' AND has_filter = 0)
BEGIN
    IF EXISTS (SELECT 1 FROM sys.key_constraints WHERE name = 'UQ_users_phone' AND parent_object_id = OBJECT_ID('users'))
        ALTER TABLE users DROP CONSTRAINT UQ_users_phone;
    ELSE
        DROP INDEX UQ_users_phone ON users;
END
GO
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('users') AND name = 'UQ_users_phone')
    CREATE UNIQUE INDEX UQ_users_phone ON users(phone) WHERE phone IS NOT NULL;
GO

-- 9. Cấu hình khung giờ và hạn mức nhóm: chỉ thêm khi bảng còn trống (không đè cấu hình Admin đã đặt)
IF NOT EXISTS (SELECT 1 FROM time_slot_configs)
    INSERT INTO time_slot_configs (day_type, slot_type, start_time, end_time) VALUES
        ('WEEKDAY', 'LOW',    '06:00', '10:00'),
        ('WEEKDAY', 'NORMAL', '10:00', '18:00'),
        ('WEEKDAY', 'PRIME',  '18:00', '22:00'),
        ('WEEKEND', 'PRIME',  '06:00', '23:59');
GO
IF NOT EXISTS (SELECT 1 FROM group_quota_configs)
    INSERT INTO group_quota_configs (movie_group, quota_percentage) VALUES (1, 55.00), (2, 32.00), (3, 13.00);
GO

-- 10. time_slot_configs: khung giờ chỉ có ngày thường và cuối tuần (ngày lễ dùng khung giờ cuối tuần)
--     Các dòng loại ngày khác (HOLIDAY) bị xóa vì không còn được sử dụng.
DELETE FROM time_slot_configs WHERE day_type NOT IN ('WEEKDAY', 'WEEKEND');
GO
-- Các ràng buộc dưới đây chỉ thêm khi còn thiếu. Nếu có báo lỗi ở UQ_tsc_day_slot thì trong cơ sở dữ liệu
-- đang có hai dòng cùng (day_type, slot_type): hãy xóa bớt một dòng rồi chạy lại.
IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE name = 'CK_tsc_day_type' AND parent_object_id = OBJECT_ID('time_slot_configs'))
    ALTER TABLE time_slot_configs ADD CONSTRAINT CK_tsc_day_type CHECK (day_type IN ('WEEKDAY','WEEKEND'));
GO
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UQ_tsc_day_slot' AND object_id = OBJECT_ID('time_slot_configs'))
    ALTER TABLE time_slot_configs ADD CONSTRAINT UQ_tsc_day_slot UNIQUE (day_type, slot_type);
GO

