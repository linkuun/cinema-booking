-- Migration: thêm phương thức thanh toán PAYOS (QR chuyển khoản qua payOS) và bỏ VNPAY, MOMO.
-- Chạy MỘT LẦN trên cơ sở dữ liệu hiện có (Hibernate ddl-auto=update không tự sửa CHECK constraint).
-- Dự án mới tạo từ database/schema.sql đã có sẵn giá trị này, không cần chạy.
-- Cơ sở dữ liệu cũ còn dòng payments.method = VNPAY hoặc MOMO sẽ báo lỗi ở bước ADD CONSTRAINT:
-- cần xử lý các dòng đó trước (hoặc dùng migration_align_srs_1_2.sql, script này tự kiểm tra và cảnh báo).

IF EXISTS (SELECT 1 FROM sys.check_constraints WHERE name = 'CK_payments_method')
    ALTER TABLE payments DROP CONSTRAINT CK_payments_method;
GO

ALTER TABLE payments
    ADD CONSTRAINT CK_payments_method CHECK (method IN ('CASH','CARD','PAYOS'));
GO
