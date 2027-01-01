package com.example.gestionale_auto.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Configuration
public class CorsConfig {

    // Configurabile con CORS_ALLOWED_ORIGINS (elenco separato da virgole) senza ricompilare
    @Value("${cors.allowed-origins:http://localhost:4200,http://localhost:4201,https://gestionale-auto-delta.vercel.app,https://mcauto.vercel.app,https://mc-auto.it,https://www.mc-auto.it}")
    private List<String> allowedOrigins;
    
    @Bean
    public CorsFilter corsFilter() {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        CorsConfiguration config = new CorsConfiguration();
        
        // ✅ CAMBIATO: false invece di true
        // Quando usi allowCredentials(true), devi specificare origin esatti (no wildcard)
        // Per applicazioni pubbliche senza autenticazione, usa false
        config.setAllowCredentials(false);
        
        // Permetti richieste dal frontend
        config.setAllowedOrigins(allowedOrigins);
        
        // ✅ IMPORTANTE: Specifica esplicitamente Content-Type
        config.setAllowedHeaders(Arrays.asList(
            "Content-Type",
            "Accept",
            "Authorization",
            "X-Requested-With",
            "Origin"
        ));
        
        config.setAllowedMethods(Arrays.asList(
            "GET", 
            "POST", 
            "PUT", 
            "DELETE", 
            "OPTIONS", 
            "PATCH"
        ));
        
        // ✅ AGGIUNTO: Esponi gli header della risposta
        config.setExposedHeaders(Arrays.asList(
            "Content-Disposition", "Content-Length", "Content-Type",
            "X-Vecto-Backup-Proof", "X-Vecto-Backup-Complete", "X-Vecto-Backup-Manifest"
        ));
        
        // ✅ AGGIUNTO: Cache della preflight request (1 ora)
        config.setMaxAge(3600L);
        
        source.registerCorsConfiguration("/**", config);
        return new CorsFilter(source);
    }
}