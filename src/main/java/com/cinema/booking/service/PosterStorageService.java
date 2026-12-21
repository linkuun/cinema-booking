package com.cinema.booking.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/**
 * Lưu ảnh poster phim do Admin tải lên (UC-06): JPG hoặc PNG, tối đa 10 MB.
 * Tệp lưu trong thư mục cấu hình {@code app.upload.poster-dir}, phục vụ qua đường dẫn tĩnh
 * {@code /images/posters/**} (xem WebConfig). Cột movies.poster_url lưu đường dẫn này.
 */
@Service
public class PosterStorageService {

    public static final long MAX_BYTES = 10L * 1024 * 1024;
    public static final String URL_PREFIX = "/images/posters/";
    /** Ảnh giữ chỗ cho phim chưa có poster. */
    public static final String DEFAULT_POSTER_URL = "/images/no-poster.svg";

    private final Path directory;

    public PosterStorageService(@Value("${app.upload.poster-dir:./uploads/posters}") String directory) {
        this.directory = Paths.get(directory).toAbsolutePath().normalize();
    }

    public Path getDirectory() {
        return directory;
    }

    /**
     * Kiểm tra loại tệp (theo nội dung, không tin tên tệp) và dung lượng rồi lưu.
     *
     * @return đường dẫn tĩnh để lưu vào movies.poster_url
     * @throws IllegalArgumentException khi tệp không hợp lệ (thông báo hiển thị cho Admin)
     */
    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn tệp poster");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("Poster tối đa 10 MB");
        }
        String extension;
        try {
            byte[] head = file.getInputStream().readNBytes(8);
            extension = detectExtension(head);
        } catch (IOException e) {
            throw new UncheckedIOException("Không đọc được tệp poster", e);
        }
        if (extension == null) {
            throw new IllegalArgumentException("Poster phải là tệp ảnh JPG hoặc PNG");
        }
        try {
            Files.createDirectories(directory);
            String fileName = UUID.randomUUID() + "." + extension;
            file.transferTo(directory.resolve(fileName));
            return URL_PREFIX + fileName;
        } catch (IOException e) {
            throw new UncheckedIOException("Không lưu được tệp poster", e);
        }
    }

    /** Xóa tệp poster cũ khi đã thay bằng tệp mới; bỏ qua nếu không phải tệp do hệ thống lưu. */
    public void deleteQuietly(String posterUrl) {
        if (posterUrl == null || !posterUrl.startsWith(URL_PREFIX)) {
            return;
        }
        String name = posterUrl.substring(URL_PREFIX.length());
        if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.contains("..")) {
            return;
        }
        try {
            Files.deleteIfExists(directory.resolve(name));
        } catch (IOException ignored) {
            // Tệp mồ côi không ảnh hưởng nghiệp vụ.
        }
    }

    private static String detectExtension(byte[] h) {
        if (h.length >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (h.length >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G'
                && h[4] == 0x0D && h[5] == 0x0A && h[6] == 0x1A && h[7] == 0x0A) {
            return "png";
        }
        return null;
    }
}
