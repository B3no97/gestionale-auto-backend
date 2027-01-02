package com.example.gestionale_auto.amministrazione.controller;

import com.example.gestionale_auto.amministrazione.service.ResetAdminAuthorizationService;
import com.example.gestionale_auto.amministrazione.service.ResetFisicoDocumentiService;
import com.example.gestionale_auto.model.User;
import com.example.gestionale_auto.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = ResetFisicoDocumentiControllerSecurityTest.Config.class)
@TestPropertySource(properties = "vecto.iva.regole.approvatore.username=vecto-admin")
class ResetFisicoDocumentiControllerSecurityTest {
    @jakarta.annotation.Resource private ResetFisicoDocumentiController controller;
    @jakarta.annotation.Resource private ResetFisicoDocumentiService reset;
    @jakarta.annotation.Resource private UserRepository users;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new SecurityExceptionAdvice()).build();
        SecurityContextHolder.clearContext();
        when(reset.anteprima()).thenReturn(Map.of("resetConsentito", true));
        when(reset.esegui(any(), any(), any())).thenReturn(Map.of("esito", "COMPLETATO"));
        when(reset.retryStorage(any(), any())).thenReturn(Map.of("storageOrfani", List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        reset(reset, users);
    }

    @Test
    void anonymousGets401OnEverySensitiveEndpoint() throws Exception {
        mvc.perform(get("/api/amministrazione/reset-fisico-documenti/backup")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/amministrazione/reset-fisico-documenti/anteprima")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/amministrazione/reset-fisico-documenti/esegui").contentType("application/json").content("{}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/amministrazione/reset-fisico-documenti/retry-storage").contentType("application/json").content("{}"))
            .andExpect(status().isUnauthorized());
        verifyNoInteractions(reset);
    }

    @Test
    void authenticatedNonAdminGets403OnEverySensitiveEndpoint() throws Exception {
        when(users.findByUsername("operatore")).thenReturn(Optional.of(user("operatore", true)));
        authenticate("operatore", "ROLE_USER");
        mvc.perform(get("/api/amministrazione/reset-fisico-documenti/backup")).andExpect(status().isForbidden());
        mvc.perform(get("/api/amministrazione/reset-fisico-documenti/anteprima")).andExpect(status().isForbidden());
        mvc.perform(post("/api/amministrazione/reset-fisico-documenti/esegui").contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/amministrazione/reset-fisico-documenti/retry-storage").contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
        verifyNoInteractions(reset);
    }

    @Test
    void configuredActiveAdminCanUseAllSensitiveEndpoints() throws Exception {
        when(users.findByUsername("vecto-admin")).thenReturn(Optional.of(user("vecto-admin", true)));
        authenticate("vecto-admin", "ROLE_USER");
        MvcResult backup = mvc.perform(get("/api/amministrazione/reset-fisico-documenti/backup").param("previewToken", "test-preview"))
            .andExpect(request().asyncStarted()).andReturn();
        mvc.perform(asyncDispatch(backup)).andExpect(status().isOk());
        mvc.perform(get("/api/amministrazione/reset-fisico-documenti/anteprima")).andExpect(status().isOk());
        mvc.perform(post("/api/amministrazione/reset-fisico-documenti/esegui").contentType("application/json").content("{}"))
            .andExpect(status().isOk());
        mvc.perform(post("/api/amministrazione/reset-fisico-documenti/retry-storage").contentType("application/json").content("{}"))
            .andExpect(status().isOk());
        MvcResult legacyBackup = mvc.perform(get("/api/amministrazione/reset-fisico-documenti/backup"))
            .andExpect(request().asyncStarted()).andReturn();
        mvc.perform(asyncDispatch(legacyBackup)).andExpect(status().isOk());
        verify(reset).validaTokenPreview("test-preview");
        verify(reset).backupTo(eq("test-preview"), any());
        verify(reset).backupTo(isNull(), any());
        verify(reset).anteprima();
        verify(reset).esegui(null, null, null);
        verify(reset).retryStorage(null, null);
    }

    @Test
    void authenticatedAccessProbeReturnsOnlyTheCurrentAdminCapability() throws Exception {
        when(users.findByUsername("operatore")).thenReturn(Optional.of(user("operatore", true)));
        authenticate("operatore", "ROLE_USER");
        mvc.perform(get("/api/amministrazione/reset-fisico-documenti/accesso"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.admin").value(false));
    }

    private void authenticate(String username, String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            username, "test", List.of(new SimpleGrantedAuthority(role))));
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

    @Configuration
    @EnableMethodSecurity
    static class Config {
        @Bean UserRepository users() { return mock(UserRepository.class); }
        @Bean ResetFisicoDocumentiService reset() { return mock(ResetFisicoDocumentiService.class); }
        @Bean ResetAdminAuthorizationService resetAdminAuthorizationService(UserRepository users) {
            return new ResetAdminAuthorizationService(users);
        }
        @Bean ResetFisicoDocumentiController controller(ResetFisicoDocumentiService reset,
                ResetAdminAuthorizationService authorization) {
            return new ResetFisicoDocumentiController(reset, authorization);
        }
    }

    @RestControllerAdvice
    static class SecurityExceptionAdvice {
        @ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
        @ResponseStatus(HttpStatus.UNAUTHORIZED)
        Map<String, String> anonymous() { return Map.of("error", "unauthorized"); }

        @ExceptionHandler(AccessDeniedException.class)
        @ResponseStatus(HttpStatus.FORBIDDEN)
        Map<String, String> forbidden() { return Map.of("error", "forbidden"); }
    }
}