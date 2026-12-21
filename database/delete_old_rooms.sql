-- ============================================================
-- XÓA 3 PHÒNG CŨ: Jardin, Songe, Rosée
-- Chạy từng bước trong SSMS trên database CinemaBookingDB
-- ⚠ CẢNH BÁO: Xóa cascade tickets → orders → showtimes → seats → rooms
-- ============================================================

USE CinemaBookingDB;
GO

-- BƯỚC 0: Kiểm tra trước (chạy SELECT để xem sẽ xóa bao nhiêu dòng)
SELECT r.id, r.name,
       COUNT(DISTINCT st.id)  AS so_suat_chieu,
       COUNT(DISTINCT se.id)  AS so_ghe
FROM rooms r
LEFT JOIN showtimes st ON st.room_id = r.id
LEFT JOIN seats se     ON se.room_id = r.id
WHERE r.name IN (N'Jardin', N'Songe', N'Rosée', N'Rosee')
GROUP BY r.id, r.name;
GO

-- ============================================================
-- CHẠY THỰC TẾ TỪ ĐÂY (sau khi đã xem kết quả BƯỚC 0)
-- ============================================================

-- BƯỚC 1: Lấy danh sách room_id cần xóa
DECLARE @roomIds TABLE (id INT);
INSERT INTO @roomIds
SELECT id FROM rooms WHERE name IN (N'Jardin', N'Songe', N'Rosée', N'Rosee');

-- BƯỚC 2: Lấy danh sách showtime_id của các phòng đó
DECLARE @showtimeIds TABLE (id INT);
INSERT INTO @showtimeIds
SELECT id FROM showtimes WHERE room_id IN (SELECT id FROM @roomIds);

-- BƯỚC 3: Xóa tickets liên quan đến các suất chiếu đó
DELETE FROM tickets WHERE showtime_id IN (SELECT id FROM @showtimeIds);

-- BƯỚC 4: Xóa order_seats nếu có (bảng trung gian nếu tồn tại)
-- DELETE FROM order_seats WHERE showtime_id IN (SELECT id FROM @showtimeIds);

-- BƯỚC 5: Xóa seat_holds liên quan
DELETE FROM seat_holds WHERE showtime_id IN (SELECT id FROM @showtimeIds);

-- BƯỚC 6: Xóa showtimes của 3 phòng
DELETE FROM showtimes WHERE room_id IN (SELECT id FROM @roomIds);

-- BƯỚC 7: Xóa ghế ngồi của 3 phòng
DELETE FROM seats WHERE room_id IN (SELECT id FROM @roomIds);

-- BƯỚC 8: Xóa bản thân 3 phòng
DELETE FROM rooms WHERE id IN (SELECT id FROM @roomIds);

-- Kiểm tra lại
SELECT COUNT(*) AS rooms_con_lai FROM rooms;
GO

PRINT 'Đã xóa thành công 3 phòng: Jardin, Songe, Rosée';
GO
