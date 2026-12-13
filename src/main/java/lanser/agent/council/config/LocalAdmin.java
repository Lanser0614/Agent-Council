package lanser.agent.council.config;

import lanser.agent.council.entity.User;
import lanser.agent.council.repo.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
class LocalAdmin {
    @Bean
    ApplicationRunner bootstrapUser(UserRepository users, PasswordEncoder passwords,
                                    @Value("${council.admin.username}") String username,
                                    @Value("${council.admin.password}") String password) {
        return args -> {
            if (!password.isBlank() && users.count() == 0) {
                users.save(new User(username, passwords.encode(password)));
            }
        };
    }
}
