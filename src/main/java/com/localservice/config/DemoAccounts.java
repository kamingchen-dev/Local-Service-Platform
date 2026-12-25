package com.localservice.config;

import com.localservice.entity.User;
import com.localservice.service.IUserService;
import com.localservice.utils.PasswordEncoder;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "localservice.demo.enabled", havingValue = "true")
public class DemoAccounts {
    @Bean
    ApplicationRunner initializeDemoPasswords(IUserService users) {
        return arguments -> {
            for (String phone : new String[]{"55501001", "55501002"}) {
                User user = users.query().eq("phone", phone).one();
                if (user != null && (user.getPassword() == null || user.getPassword().isEmpty())) {
                    users.update().eq("id", user.getId())
                            .set("password", PasswordEncoder.encode("LocalDemo2026!")).update();
                }
            }
        };
    }
}
