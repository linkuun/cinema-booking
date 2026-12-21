package com.cinema.booking.config;

import com.cinema.booking.service.PosterStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Phục vụ ảnh poster do Admin tải lên qua đường dẫn tĩnh /images/posters/** (đã được SecurityConfig cho phép
 * truy cập công khai cùng nhóm /images/**).
 */
@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final PosterStorageService posterStorageService;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = "file:" + posterStorageService.getDirectory().toString().replace('\\', '/') + "/";
        registry.addResourceHandler(PosterStorageService.URL_PREFIX + "**")
                .addResourceLocations(location);
    }
}
