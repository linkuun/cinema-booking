SET QUOTED_IDENTIFIER ON;
SET ARITHABORT ON;
USE CinemaBookingDB;
GO

-- 1. Cấu hình hệ thống
INSERT INTO system_config (id) VALUES (1);
GO

-- 2. Phòng chiếu
INSERT INTO rooms (name, status) VALUES
    (N'Jardin', 'ACTIVE'),
    (N'Songe', 'ACTIVE'),
    (N'Rosée', 'ACTIVE');
GO

-- 3. Ghế ngồi: mỗi phòng 77 ghế. Hàng A-G mỗi hàng 10 ghế (D-F là VIP, còn lại NORMAL);
--    hàng H có 7 ghế đôi COUPLE (H1-H7). Ghế đôi là một ghế, tính tiền và đánh số như mọi ghế.
DECLARE @roomId INT, @rowIdx INT, @colIdx INT, @rowChar CHAR(1);
DECLARE room_cursor CURSOR FOR SELECT id FROM rooms;
OPEN room_cursor;
FETCH NEXT FROM room_cursor INTO @roomId;
WHILE @@FETCH_STATUS = 0
BEGIN
    SET @rowIdx = 0;
    WHILE @rowIdx < 8
    BEGIN
        SET @rowChar = CHAR(65 + @rowIdx); -- 65 = 'A'
        SET @colIdx = 1;
        WHILE @colIdx <= CASE WHEN @rowIdx = 7 THEN 7 ELSE 10 END
        BEGIN
            INSERT INTO seats (room_id, seat_code, row_label, col_label, seat_type)
            VALUES (
                @roomId,
                @rowChar + CAST(@colIdx AS VARCHAR(3)),
                @rowChar,
                @colIdx,
                CASE 
                    WHEN @rowIdx BETWEEN 3 AND 5 THEN 'VIP'
                    WHEN @rowIdx = 7 THEN 'COUPLE'
                    ELSE 'NORMAL' 
                END
            );
            SET @colIdx += 1;
        END
        SET @rowIdx += 1;
    END
    FETCH NEXT FROM room_cursor INTO @roomId;
END
CLOSE room_cursor;
DEALLOCATE room_cursor;
GO

-- 3b. Khung giờ chiếu (BR-07): mỗi loại ngày chỉ có một khoảng cho mỗi loại khung giờ.
--     Giá trị khớp cách seed này gán loại khung giờ cho suất chiếu mẫu. Ngày lễ dùng khung giờ của cuối tuần.
INSERT INTO time_slot_configs (day_type, slot_type, start_time, end_time) VALUES
    ('WEEKDAY', 'LOW',    '06:00', '10:00'),
    ('WEEKDAY', 'NORMAL', '10:00', '18:00'),
    ('WEEKDAY', 'PRIME',  '18:00', '22:00'),
    ('WEEKEND', 'PRIME',  '06:00', '23:59');
GO

-- 3c. Hạn mức suất chiếu của từng nhóm phim (BR-13): 55% / 32% / 13%
INSERT INTO group_quota_configs (movie_group, quota_percentage) VALUES
    (1, 55.00),
    (2, 32.00),
    (3, 13.00);
GO

-- 4. Bảng giá vé
INSERT INTO price_configs (seat_type, day_type, price, effective_from) VALUES
    ('NORMAL', 'WEEKDAY', 75000, '2024-01-01'),
    ('VIP', 'WEEKDAY', 100000, '2024-01-01'),
    ('COUPLE', 'WEEKDAY', 150000, '2024-01-01'),
    ('NORMAL', 'WEEKEND', 90000, '2024-01-01'),
    ('VIP', 'WEEKEND', 120000, '2024-01-01'),
    ('COUPLE', 'WEEKEND', 180000, '2024-01-01'),
    ('NORMAL', 'HOLIDAY', 100000, '2024-01-01'),
    ('VIP', 'HOLIDAY', 130000, '2024-01-01'),
    ('COUPLE', 'HOLIDAY', 200000, '2024-01-01');
GO

-- 5. Phim (Đã sửa lỗi font tiếng Việt, sử dụng N'')
INSERT INTO movies (title, duration, description, poster_url, trailer_url, director, cast_members, genre, language, age_rating, release_date, movie_group, status)
VALUES 
(N'Deadpool & Wolverine', 128, N'Một Deadpool lười biếng, chán nản với cuộc sống thường nhật, bất ngờ bị kéo vào một nhiệm vụ đa vũ trụ cùng Wolverine. Sự kết hợp điên rồ và đẫm máu này hứa hẹn sẽ thay đổi lịch sử MCU mãi mãi.', 'https://image.tmdb.org/t/p/w500/8cdWjvZQUExUUTzyp4t6EDMubfO.jpg', 'https://www.youtube.com/embed/73_1biuggHI', N'Shawn Levy', N'Ryan Reynolds, Hugh Jackman, Emma Corrin', N'Hành động, Hài, Viễn tưởng', N'Tiếng Anh - Phụ đề tiếng Việt', 'T18', '2024-07-26', 1, 'SHOWING'),
(N'Kẻ Trộm Mặt Trăng 4', 95, N'Gru, Lucy cùng các cô con gái chào đón thành viên mới Gru Jr. Cả gia đình phải bỏ trốn khi đối mặt với kẻ thù mới là Maxime Le Mal và bạn gái Valentina.', 'https://image.tmdb.org/t/p/w500/wWba3TaojhK7NlGUId496PtAgaf.jpg', 'https://www.youtube.com/embed/qQlr9-rF32A', N'Chris Renaud, Patrick Delage', N'Steve Carell, Kristen Wiig, Will Ferrell', N'Hoạt hình, Hài, Gia đình', N'Tiếng Anh - Lồng tiếng Việt', 'P', '2024-07-05', 2, 'SHOWING'),
(N'Những Mảnh Ghép Cảm Xúc 2', 96, N'Tiếp tục cuộc hành trình khám phá tâm trí của Riley khi cô bé bước vào tuổi dậy thì, với sự xuất hiện của những cảm xúc mới phức tạp hơn như Lo Âu, Ghen Tị, Chán Nản và Xấu Hổ.', 'https://image.tmdb.org/t/p/w500/vn2sqVGGA1cINguzGTtyg8iW1jG.jpg', 'https://www.youtube.com/embed/LEjhY15eCx0', N'Kelsey Mann', N'Amy Poehler, Maya Hawke, Kensington Tallman', N'Hoạt hình, Phiêu lưu, Hài', N'Tiếng Anh - Phụ đề tiếng Việt', 'P', '2024-06-14', 1, 'SHOWING'),
(N'Dune: Hành Tinh Cát - Phần 2', 166, N'Paul Atreides tiếp tục hành trình trả thù những kẻ đã hủy hoại gia đình anh, đồng thời cố gắng ngăn chặn một tương lai tồi tệ mà chỉ anh mới có thể nhìn thấy.', 'https://image.tmdb.org/t/p/w500/1pdfLvkbY9ohJlCjQH2JGqqB67P.jpg', 'https://www.youtube.com/embed/Way9Dexny3w', N'Denis Villeneuve', N'Timothée Chalamet, Zendaya, Rebecca Ferguson', N'Hành động, Viễn tưởng, Phiêu lưu', N'Tiếng Anh - Phụ đề tiếng Việt', 'T13', '2024-03-01', 2, 'SHOWING'),
(N'Lật Mặt 7: Một Điều Ước', 138, N'Câu chuyện xoay quanh bà Hai - một người mẹ đơn thân tự mình nuôi 5 người con khôn lớn. Khi bà Hai gặp tai nạn không ai chăm sóc, những góc khuất trong cuộc sống của những người con dần được hé lộ.', 'https://image.tmdb.org/t/p/w500/e9s1W9gH7hW9qR9oH0M3XQjB4Q0.jpg', 'https://www.youtube.com/embed/H3tZix5E9aU', N'Lý Hải', N'Thanh Hiền, Đinh Y Nhung, Trương Minh Cường', N'Tâm lý, Gia đình', N'Tiếng Việt', 'K', '2024-04-26', 1, 'SHOWING'),
(N'Joker: Điên Có Đôi', 138, N'Tiếp nối câu chuyện của Arthur Fleck, giờ đây bị giam giữ tại Arkham Asylum, nơi anh gặp gỡ Harley Quinn và bắt đầu một mối tình điên rồ, lãng mạn nhưng đầy chết chóc.', 'https://image.tmdb.org/t/p/w500/jKBJE7oEKJ070l0pB0TqBq3n2aP.jpg', 'https://www.youtube.com/embed/xy8aJw1vYHo', N'Todd Phillips', N'Joaquin Phoenix, Lady Gaga', N'Tâm lý, Tội phạm, Nhạc kịch', N'Tiếng Anh - Phụ đề tiếng Việt', 'T18', '2024-10-04', 3, 'UPCOMING'),
(N'Venom: Kèo Cuối', 120, N'Eddie Brock và Venom phải đối mặt với thử thách lớn nhất từ trước đến nay khi một mối đe dọa mới nguy hiểm hơn bất kỳ thứ gì họ từng đối đầu xuất hiện.', 'https://image.tmdb.org/t/p/w500/aosm8NMQ3UyoBVpSxyimorCQykC.jpg', 'https://www.youtube.com/embed/__2bjWentsM', N'Kelly Marcel', N'Tom Hardy, Juno Temple, Chiwetel Ejiofor', N'Hành động, Viễn tưởng', N'Tiếng Anh - Phụ đề tiếng Việt', 'T16', '2024-10-25', 1, 'UPCOMING'),
(N'Đào, Phở và Piano', 100, N'Lấy bối cảnh trận chiến đông xuân 60 ngày đêm từ cuối năm 1946 đến đầu năm 1947 ở Hà Nội, câu chuyện xoay quanh mối tình lãng mạn giữa anh tự vệ dân phố và cô tiểu thư Hà thành.', 'https://image.tmdb.org/t/p/w500/A1x5aWwDq422eC5pQ6Y36fV0z1v.jpg', 'https://www.youtube.com/embed/8-zB9-QZ5fI', N'Phi Tiến Sơn', N'Doãn Quốc Đam, Cao Thị Thùy Linh, Trần Lực', N'Lịch sử, Chiến tranh, Tình cảm', N'Tiếng Việt', 'T13', '2024-02-10', 1, 'SHOWING'),
(N'Mai', 131, N'Mai là một người phụ nữ có số phận bi đát, làm nghề mát xa. Cô tình cờ gặp và nảy sinh tình cảm với Dương - chàng trai trẻ đào hoa, kém cô 7 tuổi. Nhưng quá khứ đen tối và định kiến xã hội liên tục bủa vây Mai.', 'https://image.tmdb.org/t/p/w500/yA5u45B1m91w5k9q84WqG523B0u.jpg', 'https://www.youtube.com/embed/bQ02Hw-y9OQ', N'Trấn Thành', N'Phương Anh Đào, Tuấn Trần, Trấn Thành, Hồng Đào', N'Tâm lý, Tình cảm', N'Tiếng Việt', 'T18', '2024-02-10', 1, 'SHOWING'),
(N'Godzilla x Kong: Đế Chế Mới', 115, N'Godzilla và Kong phải gạt bỏ mâu thuẫn, hợp tác cùng nhau để chống lại một mối đe dọa khổng lồ chưa từng được biết đến ẩn sâu trong Trái Đất rỗng, đe dọa sự tồn tại của cả hai loài và cả nhân loại.', 'https://image.tmdb.org/t/p/w500/bQ2ywkchIiaKLSEaMrcT6e29f91.jpg', 'https://www.youtube.com/embed/lV1OOlGwExM', N'Adam Wingard', N'Rebecca Hall, Brian Tyree Henry, Dan Stevens', N'Hành động, Viễn tưởng, Phiêu lưu', N'Tiếng Anh - Phụ đề tiếng Việt', 'T13', '2024-03-29', 2, 'SHOWING'),
(N'Gia Tài Của Ngoại', 125, N'Một thanh niên Thái Lan quyết định nghỉ việc để chăm sóc người bà đang mắc bệnh ung thư giai đoạn cuối. Tuy nhiên, đằng sau sự hiếu thảo đó là âm mưu chiếm đoạt khối tài sản khổng lồ mà bà để lại.', 'https://image.tmdb.org/t/p/w500/d5iil2NDW6O6yU5B6B4c0Z4O61y.jpg', 'https://www.youtube.com/embed/5U2zGq_Xw3A', N'Pat Boonnitipat', N'Putthipong Assaratanakul, Usha Seamkhum', N'Tâm lý, Gia đình, Hài', N'Tiếng Thái - Phụ đề tiếng Việt', 'K', '2024-06-07', 1, 'SHOWING'),
(N'Mickey 17', 139, N'Mickey 17 là một nhân viên cản tử được gửi đến để khai phá hành tinh băng giá Niflheim. Bất cứ khi nào anh ta chết, một cơ thể mới sẽ được tái tạo với phần lớn ký ức còn nguyên vẹn.', 'https://image.tmdb.org/t/p/w500/2L2P7d7T32G5n9N4v87C9N4H0u.jpg', 'https://www.youtube.com/embed/8-zB9-QZ5fI', N'Bong Joon-ho', N'Robert Pattinson, Steven Yeun, Naomi Ackie', N'Khoa học viễn tưởng, Tâm lý', N'Tiếng Anh - Phụ đề tiếng Việt', 'T16', '2025-01-31', 1, 'UPCOMING'),
(N'Kraven Thợ Săn', 127, N'Kraven The Hunter kể lại câu chuyện về nguồn gốc của một trong những nhân vật phản diện mang tính biểu tượng nhất của Marvel, trước khi anh ta bắt đầu mối hận thù khét tiếng với Người Nhện.', 'https://image.tmdb.org/t/p/w500/2T1B283Z92E9v5B4N7C2O9H1v.jpg', 'https://www.youtube.com/embed/8-zB9-QZ5fI', N'J.C. Chandor', N'Aaron Taylor-Johnson, Russell Crowe, Ariana DeBose', N'Hành động, Phiêu lưu, Viễn tưởng', N'Tiếng Anh - Phụ đề tiếng Việt', 'T18', '2024-12-13', 2, 'UPCOMING'),
(N'Mufasa: Vua Sư Tử', 118, N'Khám phá câu chuyện chưa từng được kể về Mufasa, từ một chú sư tử mồ côi lạc lối trở thành vị vua vĩ đại của Pride Lands, thông qua lời kể của khỉ đầu chó Rafiki.', 'https://image.tmdb.org/t/p/w500/2O1B283Z92E9v5B4N7C2O9H1v.jpg', 'https://www.youtube.com/embed/8-zB9-QZ5fI', N'Barry Jenkins', N'Aaron Pierre, Kelvin Harrison Jr., Seth Rogen', N'Hoạt hình, Phiêu lưu, Gia đình', N'Tiếng Anh - Lồng tiếng Việt', 'P', '2024-12-20', 1, 'UPCOMING'),
(N'Sonic 3', 110, N'Sonic, Tails và Knuckles phải đối mặt với đối thủ mạnh nhất từ trước đến nay, Shadow the Hedgehog, một nhân vật phản diện bí ẩn với sức mạnh không giống bất cứ thứ gì họ từng đối mặt.', 'https://image.tmdb.org/t/p/w500/2K1B283Z92E9v5B4N7C2O9H1v.jpg', 'https://www.youtube.com/embed/8-zB9-QZ5fI', N'Jeff Fowler', N'Ben Schwartz, Keanu Reeves, Jim Carrey', N'Hoạt hình, Hành động, Hài', N'Tiếng Anh - Phụ đề tiếng Việt', 'K', '2024-12-20', 2, 'UPCOMING');
GO

-- 6. Users (mật khẩu mẫu 123456, lưu dạng BCrypt như SecurityConfig yêu cầu)
INSERT INTO users (email, password_hash, full_name, role) VALUES
    ('admin@cinema.com', '$2b$10$RnNVAdEbDmsvjH.v1tEkDOZbJA.onsxW.RnQ8ac.Y62eSO7bRBhYi', N'Quản Trị Viên', 'ADMIN'),
    ('staff@cinema.com', '$2b$10$RnNVAdEbDmsvjH.v1tEkDOZbJA.onsxW.RnQ8ac.Y62eSO7bRBhYi', N'Nhân Viên Bán Vé', 'STAFF');
GO

DECLARE @i INT = 1;
WHILE @i <= 20
BEGIN
    INSERT INTO users (email, password_hash, full_name, phone, role)
    VALUES (
        'user' + CAST(@i AS VARCHAR) + '@cinema.com', 
        '$2b$10$RnNVAdEbDmsvjH.v1tEkDOZbJA.onsxW.RnQ8ac.Y62eSO7bRBhYi', 
        N'Khách hàng ' + CAST(@i AS VARCHAR),
        '090' + RIGHT('0000000' + CAST(@i AS VARCHAR), 7),
        'CUSTOMER'
    );
    SET @i += 1;
END
GO

-- 7. Sinh suất chiếu tự động cho các phim đang chiếu (status = 'SHOWING')
-- Yêu cầu: 7 ngày kể từ hiện tại, mỗi phim 3 suất/ngày. Tổng cộng dùng 3 loop.
-- 3 phòng chiếu, không trùng lấp trong cùng 1 phòng, phân loại giờ PRIME/NORMAL/LOW
DECLARE @curDate DATE = CAST(GETDATE() AS DATE);
DECLARE @endDate DATE = DATEADD(day, 6, @curDate);

WHILE @curDate <= @endDate
BEGIN
    DECLARE @room1Time DATETIME2 = DATEADD(hour, 8, CAST(@curDate AS DATETIME2));
    DECLARE @room2Time DATETIME2 = DATEADD(hour, 8, CAST(@curDate AS DATETIME2));
    DECLARE @room3Time DATETIME2 = DATEADD(hour, 8, CAST(@curDate AS DATETIME2));
    
    DECLARE @loop INT = 1;
    -- Chạy 3 vòng, mỗi phim đang chiếu sẽ có đúng 3 suất mỗi ngày
    WHILE @loop <= 3
    BEGIN
        DECLARE movie_cursor CURSOR FOR SELECT id, duration FROM movies WHERE status = 'SHOWING';
        DECLARE @mId INT, @dur INT;
        OPEN movie_cursor;
        FETCH NEXT FROM movie_cursor INTO @mId, @dur;
        
        WHILE @@FETCH_STATUS = 0
        BEGIN
            -- Tìm phòng rảnh sớm nhất
            DECLARE @chosenRoom INT;
            DECLARE @chosenTime DATETIME2;
            
            IF @room1Time <= @room2Time AND @room1Time <= @room3Time
            BEGIN
                SET @chosenRoom = 1;
                SET @chosenTime = @room1Time;
            END
            ELSE IF @room2Time <= @room1Time AND @room2Time <= @room3Time
            BEGIN
                SET @chosenRoom = 2;
                SET @chosenTime = @room2Time;
            END
            ELSE
            BEGIN
                SET @chosenRoom = 3;
                SET @chosenTime = @room3Time;
            END
            
            -- BR-11: giờ kết thúc = giờ bắt đầu + thời lượng phim + 15 phút đệm dọn phòng
            DECLARE @endTime DATETIME2 = DATEADD(minute, @dur + 15, @chosenTime);
            
            DECLARE @slotHour INT = DATEPART(hour, @chosenTime);
            DECLARE @isWeekend BIT = CASE WHEN DATENAME(weekday, @curDate) IN ('Saturday', 'Sunday') THEN 1 ELSE 0 END;
            DECLARE @slotType VARCHAR(10) = 'NORMAL';
            
            IF @isWeekend = 1 OR (@slotHour >= 18 AND @slotHour <= 22)
                SET @slotType = 'PRIME';
            ELSE IF @slotHour < 10 OR @slotHour >= 22
                SET @slotType = 'LOW';
            
            INSERT INTO showtimes (movie_id, room_id, start_time, end_time, slot_type, status, is_degraded_slot)
            VALUES (@mId, @chosenRoom, @chosenTime, @endTime, @slotType, 'SCHEDULED', 0);
            
            -- Thời gian trống tiếp theo của phòng = end_time (đã gồm 15 phút dọn phòng)
            IF @chosenRoom = 1 SET @room1Time = @endTime;
            IF @chosenRoom = 2 SET @room2Time = @endTime;
            IF @chosenRoom = 3 SET @room3Time = @endTime;
            
            FETCH NEXT FROM movie_cursor INTO @mId, @dur;
        END
        
        CLOSE movie_cursor;
        DEALLOCATE movie_cursor;
        
        SET @loop = @loop + 1;
    END
    
    SET @curDate = DATEADD(day, 1, @curDate);
END
GO

-- 8. Kiểm tra kết quả thêm suất chiếu
SELECT m.title, COUNT(s.id) AS so_suat_chieu
FROM movies m LEFT JOIN showtimes s ON m.id = s.movie_id
WHERE m.status = 'SHOWING'
GROUP BY m.title;
GO
