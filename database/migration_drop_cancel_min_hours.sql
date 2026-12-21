-- Migration: bỏ cột cancel_min_hours_before_showtime khỏi system_config.
-- Lý do: chức năng hủy vé đã bị loại khỏi hệ thống nên cột không còn được dùng.
-- Chạy MỘT LẦN trên cơ sở dữ liệu hiện có. Dự án mới tạo từ database/schema.sql không cần chạy.

IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID('system_config') AND name = 'cancel_min_hours_before_showtime')
BEGIN
    -- Gỡ ràng buộc DEFAULT (tên do SQL Server tự đặt) trước khi xóa cột
    DECLARE @df NVARCHAR(256);
    SELECT @df = dc.name
    FROM sys.default_constraints dc
    JOIN sys.columns c ON c.object_id = dc.parent_object_id AND c.column_id = dc.parent_column_id
    WHERE dc.parent_object_id = OBJECT_ID('system_config') AND c.name = 'cancel_min_hours_before_showtime';
    IF @df IS NOT NULL EXEC('ALTER TABLE system_config DROP CONSTRAINT ' + @df);

    ALTER TABLE system_config DROP COLUMN cancel_min_hours_before_showtime;
END
GO
