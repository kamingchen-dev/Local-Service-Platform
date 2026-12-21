package com.hmdp.config;

import com.hmdp.service.UserSessions;
import com.hmdp.utils.LoginInterceptor;
import com.hmdp.utils.RefreshTokenInterceptor;
import com.hmdp.utils.SystemConstants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Paths;

@Configuration
public class MvcConfig implements WebMvcConfigurer {
    private final UserSessions sessions;
    private final long managerId;

    public MvcConfig(UserSessions sessions, @Value("${hmdp.manager-id:0}") long managerId) {
        this.sessions = sessions;
        this.managerId = managerId;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RefreshTokenInterceptor(sessions)).order(0);
        registry.addInterceptor(new LoginInterceptor(managerId)).order(1);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String uploadDirectory = Paths.get(SystemConstants.IMAGE_UPLOAD_DIR).toAbsolutePath().normalize()
                .toUri().toString();
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(uploadDirectory.endsWith("/") ? uploadDirectory : uploadDirectory + "/");
    }
}
