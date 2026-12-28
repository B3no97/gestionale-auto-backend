package com.example.gestionale_auto.config;

import com.example.gestionale_auto.model.User;
import com.example.gestionale_auto.repository.UserRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Profile("staging")
public class StagingAdminSeed implements ApplicationRunner {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final Environment env;

    public StagingAdminSeed(UserRepository users, PasswordEncoder encoder, Environment env) {
        this.users = users;
        this.encoder = encoder;
        this.env = env;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!env.getProperty("STAGING_SEED_ADMIN_ENABLED", Boolean.class, false)) return;
        String username = required("STAGING_ADMIN_USERNAME");
        String email = required("STAGING_ADMIN_EMAIL");
        String password = required("STAGING_ADMIN_PASSWORD");
        String name = required("STAGING_ADMIN_NAME");
        if (password.length() < 16) throw new IllegalStateException("STAGING_ADMIN_PASSWORD must be at least 16 characters");
        if (users.findByUsername(username).isPresent()) return;
        if (users.findByEmail(email).isPresent()) throw new IllegalStateException("Staging seed email already belongs to another account");
        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setPassword(encoder.encode(password));
        user.setNomeCompleto(name);
        user.setEnabled(true);
        user.setAccountNonExpired(true);
        user.setAccountNonLocked(true);
        user.setCredentialsNonExpired(true);
        users.save(user);
    }

    private String required(String key) {
        String value = env.getProperty(key);
        if (value == null || value.isBlank()) throw new IllegalStateException(key + " is required when staging seed is enabled");
        return value.trim();
    }
}
