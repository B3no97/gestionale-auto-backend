package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.model.User;
import com.example.gestionale_auto.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResetAdminAuthorizationServiceTest {
    private UserRepository users;
    private ResetAdminAuthorizationService authorization;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        authorization = new ResetAdminAuthorizationService(users);
        ReflectionTestUtils.setField(authorization, "adminUsername", "vecto-admin");
    }

    @Test
    void configuredAdminMustExistAndBeEnabledInDatabase() {
        User admin = user("vecto-admin", true);
        when(users.findByUsername("vecto-admin")).thenReturn(Optional.of(admin));
        var authentication = new UsernamePasswordAuthenticationToken("vecto-admin", "test",
            List.of(new SimpleGrantedAuthority("ROLE_USER")));
        assertTrue(authorization.isAdmin(authentication));
    }

    @Test
    void authenticatedNonAdminIsDeniedEvenWhenUserExists() {
        when(users.findByUsername("operatore")).thenReturn(Optional.of(user("operatore", true)));
        var authentication = new UsernamePasswordAuthenticationToken("operatore", "test",
            List.of(new SimpleGrantedAuthority("ROLE_USER")));
        assertFalse(authorization.isAdmin(authentication));
    }

    @Test
    void configuredAdminMissingOrDisabledFailsClosed() {
        when(users.findByUsername("vecto-admin")).thenReturn(Optional.empty());
        var authentication = new UsernamePasswordAuthenticationToken("vecto-admin", "test",
            List.of(new SimpleGrantedAuthority("ROLE_USER")));
        assertFalse(authorization.isAdmin(authentication));

        when(users.findByUsername("vecto-admin")).thenReturn(Optional.of(user("vecto-admin", false)));
        assertFalse(authorization.isAdmin(authentication));
    }

    @Test
    void roleAdminStillRequiresExistingActiveDatabaseAccount() {
        var authentication = new UsernamePasswordAuthenticationToken("role-admin", "test",
            List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        when(users.findByUsername("role-admin")).thenReturn(Optional.empty());
        assertFalse(authorization.isAdmin(authentication));
        when(users.findByUsername("role-admin")).thenReturn(Optional.of(user("role-admin", true)));
        assertTrue(authorization.isAdmin(authentication));
    }

    @Test
    void anonymousAuthenticationIsDenied() {
        assertFalse(authorization.isAdmin(null));
        var anonymous = new UsernamePasswordAuthenticationToken("anonymousUser", "N/A",
            List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS")));
        assertFalse(authorization.isAdmin(anonymous));
    }

    private User user(String username, boolean enabled) {
        User user = new User();
        user.setUsername(username);
        user.setEnabled(enabled);
        user.setAccountNonExpired(true);
        user.setAccountNonLocked(true);
        user.setCredentialsNonExpired(true);
        return user;
    }
}