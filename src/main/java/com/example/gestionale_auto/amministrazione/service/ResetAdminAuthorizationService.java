package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.model.User;
import com.example.gestionale_auto.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * Accesso amministrativo al reset fisico.
 * ROLE_ADMIN è accettato solo per un account esistente e attivo nel DB.
 * In assenza del ruolo, è ammesso esclusivamente l'username amministratore
 * configurato tramite la proprietà già esistente vecto.iva.regole.approvatore.username.
 * Configurazione vuota, utente assente o account disabilitato => fail closed.
 */
@Service("resetAdminAuthorizationService")
@RequiredArgsConstructor
public class ResetAdminAuthorizationService {
    private final UserRepository users;

    @Value("${vecto.iva.regole.approvatore.username:}")
    private String adminUsername;

    public boolean isAdmin(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null || authentication.getName().isBlank()) {
            return false;
        }
        User user = users.findByUsername(authentication.getName()).orElse(null);
        if (!accountAttivo(user)) return false;

        boolean roleAdmin = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(Objects::nonNull)
                .anyMatch("ROLE_ADMIN"::equals);
        if (roleAdmin) return true;

        return adminUsername != null && !adminUsername.isBlank()
                && adminUsername.trim().equalsIgnoreCase(user.getUsername());
    }

    private boolean accountAttivo(User user) {
        return user != null && Boolean.TRUE.equals(user.getEnabled())
                && Boolean.TRUE.equals(user.isAccountNonExpired())
                && Boolean.TRUE.equals(user.isAccountNonLocked())
                && Boolean.TRUE.equals(user.isCredentialsNonExpired());
    }
}