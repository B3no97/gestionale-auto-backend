package com.example.gestionale_auto.config;

import com.example.gestionale_auto.model.User;
import com.example.gestionale_auto.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.Optional;
import static org.mockito.Mockito.*;

class StagingAdminSeedTest {
    @Test void createsSeedOnlyWhenEnabledAndIsIdempotent() throws Exception {
        UserRepository users = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        Environment env = mock(Environment.class);
        when(env.getProperty("STAGING_SEED_ADMIN_ENABLED", Boolean.class, false)).thenReturn(true);
        when(env.getProperty("STAGING_ADMIN_USERNAME")).thenReturn("stage-admin");
        when(env.getProperty("STAGING_ADMIN_EMAIL")).thenReturn("stage-admin@example.invalid");
        when(env.getProperty("STAGING_ADMIN_PASSWORD")).thenReturn("a-long-random-test-password");
        when(env.getProperty("STAGING_ADMIN_NAME")).thenReturn("Staging Admin");
        when(users.findByUsername("stage-admin")).thenReturn(Optional.empty(), Optional.of(new User()));
        when(users.findByEmail("stage-admin@example.invalid")).thenReturn(Optional.empty());
        when(encoder.encode("a-long-random-test-password")).thenReturn("encoded");
        StagingAdminSeed seed = new StagingAdminSeed(users, encoder, env);
        seed.run(new DefaultApplicationArguments(new String[]{}));
        seed.run(new DefaultApplicationArguments(new String[]{}));
        verify(users, times(1)).save(any(User.class));
    }

    @Test void doesNothingWhenDisabled() throws Exception {
        UserRepository users = mock(UserRepository.class);
        Environment env = mock(Environment.class);
        when(env.getProperty("STAGING_SEED_ADMIN_ENABLED", Boolean.class, false)).thenReturn(false);
        new StagingAdminSeed(users, mock(PasswordEncoder.class), env).run(new DefaultApplicationArguments(new String[]{}));
        verifyNoInteractions(users);
    }
}
