package com.example.gestionale_auto.controller;

import com.example.gestionale_auto.VectoBuildInfo;
import com.example.gestionale_auto.dto.*;
import com.example.gestionale_auto.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController {

    private final AuthService authService;

    // Con la registrazione aperta chiunque potrebbe creare un account e vedere/modificare
    // auto e movimenti. Si riattiva solo in caso di necessità con REGISTRATION_ENABLED=true.
    @org.springframework.beans.factory.annotation.Value("${app.registration.enabled:false}")
    private boolean registrationEnabled;

    /**
     * ✅ REGISTRAZIONE
     */
    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest request) {
        if (!registrationEnabled) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error", "Registrazione non disponibile"));
        }
        try {
            log.info("Tentativo registrazione per username: {}", request.getUsername());
            AuthResponse response = authService.register(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
            
        } catch (RuntimeException e) {
            log.error("Errore registrazione: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * ✅ LOGIN
     */
    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
        try {
            log.info("Tentativo login per username: {}", request.getUsername());
            AuthResponse response = authService.login(request);
            return ResponseEntity.ok(response);
            
        } catch (RuntimeException e) {
            log.error("Errore login: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", "Credenziali non valide"));
        }
    }

    /**
     * ✅ GET CURRENT USER
     */
    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            String username = authentication.getName();
            
            UserResponse user = authService.getCurrentUser(username);
            return ResponseEntity.ok(user);
            
        } catch (RuntimeException e) {
            log.error("Errore recupero utente corrente: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "Utente non trovato"));
        }
    }

    /**
     * ✅ CAMBIO PASSWORD
     */
    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            String username = authentication.getName();
            
            authService.changePassword(username, request);
            
            return ResponseEntity.ok(Map.of("message", "Password cambiata con successo"));
            
        } catch (RuntimeException e) {
            log.error("Errore cambio password: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * ✅ LOGOUT (endpoint simbolico - il logout reale è client-side)
     */
    @PostMapping("/logout")
    public ResponseEntity<?> logout() {
        log.info("Logout effettuato");
        return ResponseEntity.ok(Map.of("message", "Logout effettuato con successo"));
    }

    /**
     * ✅ HEALTH CHECK
     */
    @GetMapping("/health")
    public ResponseEntity<?> health() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of(
            "status", "UP",
            "environment", runtimeEnvironment(),
            "service", "VECTO backend",
            "database", "NOT_CHECKED",
            "check", "LIGHTWEIGHT_PROCESS_ONLY",
            "timestamp", System.currentTimeMillis()
        ));
    }

    /** Provenienza runtime leggera: non apre connessioni DB e non interroga repository. */
    @GetMapping("/version")
    public ResponseEntity<?> version() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of(
            "status", "UP",
            "environment", runtimeEnvironment(),
            "service", "VECTO backend",
            "apiVersion", VectoBuildInfo.VERSION,
            "buildVersion", VectoBuildInfo.VERSION,
            "commit", firstEnvironmentValue("RENDER_GIT_COMMIT", "VECTO_BUILD_COMMIT", "GIT_COMMIT"),
            "serviceId", firstEnvironmentValue("RENDER_SERVICE_ID", "VECTO_BUILD_VERSION"),
            "deployId", firstEnvironmentValue("RENDER_DEPLOY_ID", "VECTO_DEPLOY_ID"),
            "timestamp", System.currentTimeMillis()
        ));
    }

    private String runtimeEnvironment() {
        String profile = System.getenv("SPRING_PROFILES_ACTIVE");
        if (profile == null || profile.isBlank()) return "LOCAL_OR_DEFAULT";
        return java.util.Arrays.stream(profile.split(","))
            .map(String::trim)
            .anyMatch("staging"::equalsIgnoreCase) ? "STAGING" : "PRODUCTION";
    }

    private String firstEnvironmentValue(String... names) {
        for (String name : names) {
            String value = System.getenv(name);
            if (value != null && !value.isBlank()) return value.trim();
        }
        return "unknown";
    }
}